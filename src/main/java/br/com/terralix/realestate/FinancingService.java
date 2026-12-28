package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.rental.RentalStorage;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.storage.SqlWork;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/**
 * Terrenos vendidos em parcelas: cobra cada uma no vencimento e, depois de atraso demais, devolve o terreno a
 * quem vendeu. Os itens dos baús vão para o guarda-volumes de quem comprou. Usado na thread principal.
 */
public final class FinancingService {

    private final Context context;
    private final Market market;
    private final RentalStorage storage;
    private final Payments payments;
    private final Payouts payouts;
    private final MailService mail;
    /** A última vez que o plugin tentou cobrar cada parcela atrasada. */
    private final Map<Long, Instant> tried = new HashMap<>();
    /** Terrenos cujos baús estão sendo esvaziados para voltar a quem vendeu. */
    private final Set<Long> returning = new HashSet<>();

    FinancingService(Context context, Market market, RentalStorage storage, Payments payments, Payouts payouts,
                     MailService mail) {
        this.context = context;
        this.market = market;
        this.storage = storage;
        this.payments = payments;
        this.payouts = payouts;
        this.mail = mail;
    }

    void clear() {
        tried.clear();
        returning.clear();
    }

    private EstateSettings.Financing rules() {
        return market.settings().financing();
    }

    public Optional<Financing> of(Claim claim) {
        return Optional.ofNullable(market.financings.get(claim.id()));
    }

    /** As compras que o jogador ainda paga e as vendas que ele ainda recebe. */
    public List<Financing> involving(UUID player) {
        return market.financings.values().stream()
                .filter(financing -> financing.buyer().equals(player) || financing.seller().equals(player))
                .sorted(Comparator.comparing(Financing::dueAt)).toList();
    }

    /** Quanto falta para o terreno voltar a quem vendeu, em um atraso. */
    public Duration timeLeft(Financing financing) {
        Duration left = rules().tolerance().minus(financing.late());
        return left.isNegative() ? Duration.ZERO : left;
    }

    /** Paga {@code count} parcelas de uma vez. Quem chama já usou {@link Payments#canPay}. */
    public CompletableFuture<Financing> pay(Claim claim, Financing financing, int count) {
        double amount = Money.cents(financing.installment() * count);
        Financing paid = financing.afterPaying(count, Instant.now());
        boolean last = paid.remaining() == 0;
        return payments.pay(financing.buyer(), amount, () -> market.change(claim, connection -> {
            EstateRepository.update(connection, paid);
            if (!financing.official()) {
                SaleService.paySeller(connection, financing.seller(), claim.name(), amount, financing.tax());
            }
            if (last) {
                EstateRepository.finishFinancing(connection, financing.id(), "PAID");
                EstateRepository.log(connection, claim.id(), financing.buyer(), "FINANCING_PAID", "venda=" + financing.sale());
            }
            return paid;
        })).thenApply(saved -> {
            tried.remove(financing.id());
            if (last) {
                market.removeFinancing(claim.id());
                mail.notify(saved.buyer(), "imobiliaria.aviso.quitou", about(claim, saved));
                mail.notify(saved.seller(), "imobiliaria.aviso.foi-quitado", about(claim, saved));
            } else {
                market.put(saved);
            }
            payouts.deliver();
            return saved;
        });
    }

    // O tempo

    /** @param elapsed quanto passou desde a revisão anterior */
    void review(Instant now, Duration elapsed) {
        if (!context.economy().isAvailable()) {
            return;
        }
        for (Financing financing : List.copyOf(market.financings.values())) {
            Claim claim = context.claims().byId(financing.claim()).filter(c -> c.isOwnedBy(financing.buyer())).orElse(null);
            if (claim == null) {
                Market.ignoreBusy(context, cancel(financing), "Falha ao encerrar as parcelas " + financing.id() + ".");
            } else if (!financing.dueAt().isAfter(now) && !returning.contains(financing.claim())) {
                collect(claim, financing, now, elapsed);
            }
        }
    }

    private void collect(Claim claim, Financing financing, Instant now, Duration elapsed) {
        Instant last = tried.get(financing.id());
        String failure = "Falha ao cobrar a parcela do terreno " + claim.id() + ".";
        boolean retry = !financing.isLate() || last == null || !last.plus(rules().retry()).isAfter(now);
        if (retry && context.economy().has(financing.buyer(), financing.installment())) {
            Market.ignoreBusy(context, pay(claim, financing, 1).thenAccept(paid -> {
                if (paid.remaining() > 0) {
                    mail.notify(paid.buyer(), "imobiliaria.aviso.parcela-paga", about(claim, paid));
                }
            }), failure);
            return;
        }
        if (retry) {
            tried.put(financing.id(), now);
        }
        Financing late = financing.withLate(financing.late().plus(elapsed));
        if (late.late().compareTo(rules().tolerance()) >= 0) {
            Market.ignoreBusy(context, takeBack(claim, late), "Falha ao devolver o terreno " + claim.id() + ".");
            return;
        }
        Market.ignoreBusy(context, market.change(claim, connection -> {
            EstateRepository.update(connection, late);
            return late;
        }).thenAccept(saved -> {
            market.put(saved);
            if (!financing.isLate()) {
                mail.notify(saved.buyer(), "imobiliaria.aviso.parcela-atrasada", about(claim, saved));
                mail.notify(saved.seller(), "imobiliaria.aviso.comprador-atrasado", about(claim, saved));
            }
        }), failure);
    }

    /**
     * Devolve o terreno a quem vendeu, que fica com o que já recebeu. Os baús são esvaziados antes e depois da
     * troca: nada do que o comprador guardou passa para outra pessoa.
     */
    private CompletableFuture<Void> takeBack(Claim claim, Financing financing) {
        returning.add(claim.id());
        UUID buyer = financing.buyer();
        return empty(claim, buyer).thenCompose(first -> context.claims().sell(current(claim), financing.seller(), buyer, connection -> {
            EstateRepository.finishFinancing(connection, financing.id(), "DEFAULTED");
            EstateRepository.close(connection, claim.id());
            RentalService.clearOffers(connection, claim.id());
            EstateRepository.log(connection, claim.id(), null, "FINANCING_DEFAULTED", "venda=" + financing.sale()
                    + "; comprador=" + buyer + "; pagas=" + financing.paid() + "/" + financing.installments());
            return first;
        })).thenCompose(first -> {
            market.close(claim.id());
            market.removeFinancing(claim.id());
            tried.remove(financing.id());
            return empty(claim, buyer).thenApply(second -> first + second);
        }).thenAccept(stored -> {
            TagResolver about = TagResolver.resolver(about(claim, financing), unparsed("quantidade", String.valueOf(stored)));
            mail.notify(buyer, "imobiliaria.aviso.perdeu", about);
            mail.notify(financing.seller(), "imobiliaria.aviso.voltou", about);
        }).whenComplete((ignored, error) -> returning.remove(claim.id()));
    }

    private CompletableFuture<Integer> empty(Claim claim, UUID buyer) {
        World world = context.server().getWorld(claim.area().world());
        if (world == null) {
            return CompletableFuture.completedFuture(0);
        }
        return storage.collect(world, new Subdivision.Box(claim.area().minX(), Subdivision.Box.BOTTOM, claim.area().minZ(),
                claim.area().maxX(), Subdivision.Box.TOP, claim.area().maxZ()), buyer, claim.name());
    }

    private Claim current(Claim claim) {
        return context.claims().byId(claim.id()).orElse(claim);
    }

    /** A administração tirou o terreno do comprador: ninguém deve mais nada. */
    CompletableFuture<Void> cancel(Financing financing) {
        Claim claim = context.claims().byId(financing.claim()).orElse(null);
        SqlWork<@Nullable Void> saving = connection -> {
            EstateRepository.finishFinancing(connection, financing.id(), "CANCELLED");
            return null;
        };
        return (claim == null ? context.write(saving) : market.change(claim, saving)).thenRun(() -> {
            market.removeFinancing(financing.claim());
            tried.remove(financing.id());
            TagResolver about = unparsed("terreno", claim == null ? "#" + financing.claim() : claim.name());
            mail.notify(financing.buyer(), "imobiliaria.aviso.parcelas-canceladas", about);
            mail.notify(financing.seller(), "imobiliaria.aviso.parcelas-canceladas", about);
        });
    }

    private TagResolver about(Claim claim, Financing financing) {
        return TagResolver.resolver(unparsed("terreno", claim.name()), unparsed("jogador", context.names().of(financing.buyer())),
                unparsed("preco", payments.format(financing.installment())), unparsed("pagas", String.valueOf(financing.paid())),
                unparsed("parcelas", String.valueOf(financing.installments())),
                unparsed("falta", payments.format(financing.debt())), unparsed("tempo", Durations.text(timeLeft(financing))),
                unparsed("prazo", Durations.text(Duration.between(Instant.now(), financing.dueAt()))),
                unparsed("id", String.valueOf(claim.id())));
    }
}
