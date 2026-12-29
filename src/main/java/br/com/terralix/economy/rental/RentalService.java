package br.com.terralix.economy.rental;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.RentalSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Money;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/**
 * Aluguel de subterrenos: o que o dono e o inquilino fazem. O que acontece sozinho com o tempo fica em
 * {@link RentalReview}. Usado na thread principal, onde os futuros também terminam.
 */
public final class RentalService {

    public static final String MODULE = "aluguel";
    public static final int MAX_RULES_LENGTH = 200;

    public enum Problem {
        NOT_OFFERED, NO_PROPOSAL, PLEDGED, TAKEN, OWN, TOO_MANY, TOO_FAR_AHEAD, NOT_RENEWABLE, CLOSING, OWNER_CANNOT_REFUND
    }

    /** Por que um contrato termina. */
    public enum Ending { TERM, TENANT, OWNER, ADMINISTRATION, UNPAID }

    /**
     * O acerto de contas no fim de um contrato.
     *
     * @param refund   o tempo pago que sobrou, que o dono devolve
     * @param retained a parte da caução que vai para o dono
     * @param returned a parte da caução que volta para o inquilino
     */
    public record Settlement(double refund, double retained, double returned) {
    }

    private final Context context;
    private final Payments payments;
    private final MailService mail;
    private final RentalLedger ledger;
    private final Payouts payouts;
    private final RentalStorage storage;
    /** Contratos cujos baús estão sendo esvaziados. */
    private final Set<Long> finishing = new HashSet<>();

    public RentalService(Context context, Payments payments, Payouts payouts, MailService mail, ContainerAccess containers) {
        this.context = context;
        this.payments = payments;
        this.mail = mail;
        this.ledger = new RentalLedger(context);
        this.payouts = payouts;
        this.storage = new RentalStorage(context, containers);
    }

    void activate() {
        ledger.activate();
        storage.activate();
    }

    void deactivate() {
        ledger.deactivate();
        storage.deactivate();
        finishing.clear();
    }

    RentalLedger ledger() {
        return ledger;
    }

    Payouts payouts() {
        return payouts;
    }

    public RentalStorage storage() {
        return storage;
    }

    // Consultas

    /** O que o dono pede por um lugar que qualquer um pode alugar. */
    public Optional<RentalTerms> offer(Subdivision subdivision) {
        return ledger.offer(subdivision.id()).filter(RentalRepository.Offer::open).map(RentalRepository.Offer::terms);
    }

    /** As condições que o dono deixou, mesmo que o lugar não esteja para alugar. */
    public RentalTerms terms(Subdivision subdivision) {
        return ledger.offer(subdivision.id()).map(RentalRepository.Offer::terms).orElse(RentalTerms.DEFAULT);
    }

    public Optional<Rental> rental(Subdivision subdivision) {
        return ledger.rental(subdivision.id());
    }

    public Optional<Rental> proposal(Subdivision subdivision) {
        return ledger.proposal(subdivision.id());
    }

    public boolean hasRentals(Claim claim) {
        return claim.subdivisions().stream().anyMatch(subdivision -> rental(subdivision).isPresent());
    }

    /** Os contratos em andamento de um inquilino, inclusive os em encerramento. */
    public List<Rental> of(UUID tenant) {
        return ledger.rentals().stream().filter(rental -> rental.tenant().equals(tenant))
                .sorted(Comparator.comparing(Rental::paidUntil)).toList();
    }

    public List<Rental> proposalsFor(UUID player) {
        return ledger.proposals().stream().filter(proposal -> proposal.tenant().equals(player))
                .sorted(Comparator.comparing(Rental::createdAt)).toList();
    }

    /** Todos os lugares que alguém pode alugar agora. */
    public Map<Subdivision, Claim> available() {
        Map<Subdivision, Claim> available = new LinkedHashMap<>();
        for (Claim claim : context.claims().all()) {
            for (Subdivision subdivision : claim.subdivisions()) {
                if (offer(subdivision).isPresent() && rental(subdivision).isEmpty()) {
                    available.put(subdivision, claim);
                }
            }
        }
        return available;
    }

    /** Até quando uma proposta espera resposta. */
    public Instant expiresAt(Rental proposal) {
        return proposal.createdAt().plus(settings().proposalTime());
    }

    /** Quanto falta para a retirada dos itens acabar. */
    public Duration withdrawalLeft(Rental rental) {
        Duration left = settings().withdrawal().minus(rental.state().clock());
        return left.isNegative() ? Duration.ZERO : left;
    }

    public CompletableFuture<List<RentalPayment>> payments(UUID player, int limit) {
        return context.read(connection -> RentalRepository.payments(connection, player, limit));
    }

    /** O nome do lugar de um contrato, como "Vila/Loja 1". */
    public static String describe(Claim claim, Rental rental) {
        return claim.name() + "/" + claim.subdivision(rental.subdivision()).map(Subdivision::name).orElse("?");
    }

    // O dono

    /** Abre a oferta para qualquer um. Um contrato em andamento volta a poder ser renovado. */
    public CompletableFuture<Void> offer(Claim claim, Subdivision subdivision, RentalTerms terms, UUID actor) {
        return ledger.saveOffer(claim, subdivision, new RentalRepository.Offer(terms, true), actor, "RENTAL_OFFERED")
                .thenCompose(ignored -> setRenewable(claim, subdivision, true));
    }

    /** Muda as condições dos próximos contratos. */
    public CompletableFuture<Void> setTerms(Claim claim, Subdivision subdivision, RentalTerms terms, UUID actor) {
        return ledger.saveOffer(claim, subdivision,
                new RentalRepository.Offer(terms, offer(subdivision).isPresent()), actor, "RENTAL_TERMS");
    }

    /**
     * Ninguém novo aluga. Um contrato em andamento vai até o fim combinado ou, se for por tempo
     * indeterminado, até o próximo vencimento.
     */
    public CompletableFuture<Void> withdraw(Claim claim, Subdivision subdivision, UUID actor) {
        Optional<Rental> proposal = proposal(subdivision);
        return ledger.saveOffer(claim, subdivision, new RentalRepository.Offer(terms(subdivision), false), actor,
                "RENTAL_WITHDRAWN").thenCompose(ignored -> proposal.map(ledger::dropProposal)
                        .orElseGet(() -> CompletableFuture.completedFuture(null)))
                .thenCompose(ignored -> setRenewable(claim, subdivision, false));
    }

    /** Tira as ofertas e as propostas de um terreno vendido. Roda na transação da venda. */
    public static void clearOffers(Connection connection, long claim) throws SQLException {
        RentalRepository.clearOffers(connection, claim);
    }

    /** O mesmo que {@link #clearOffers}, na memória, depois que a venda foi gravada. */
    public void forgetOffers(Claim claim) {
        claim.subdivisions().forEach(subdivision -> ledger.forgetOffer(subdivision.id()));
    }

    private CompletableFuture<Void> setRenewable(Claim claim, Subdivision subdivision, boolean renewable) {
        Optional<Rental> rental = rental(subdivision).filter(r -> r.status() != RentalStatus.CLOSING
                && r.state().renewable() != renewable);
        if (rental.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return ledger.save(current(claim), rental.get().withRenewable(renewable), RentalLedger.Extra.NOTHING).thenAccept(saved ->
                mail.notify(saved.tenant(), renewable ? "aluguel.inquilino.renova" : "aluguel.inquilino.nao-renova",
                        unparsed("lugar", describe(claim, saved)), unparsed("tempo",
                                Durations.text(Duration.between(Instant.now(), saved.paidUntil())))));
    }

    /** Durante um contrato, o dono só pode dar mais permissões do que as combinadas. */
    public CompletableFuture<Void> grant(Claim claim, Rental rental, Collection<ClaimAction> actions) {
        return ledger.save(claim, rental.withTerms(rental.terms().withActions(actions, true)), RentalLedger.Extra.NOTHING)
                .thenAccept(saved -> mail.notify(saved.tenant(), "aluguel.inquilino.permissao",
                        unparsed("lugar", describe(claim, saved))));
    }

    /** Se {@code tenant} pode receber uma proposta para o lugar. */
    public Optional<Problem> checkPropose(UUID tenant, Claim claim, Subdivision subdivision) {
        return rental(subdivision).isPresent() ? Optional.of(Problem.TAKEN)
                : claim.isOwnedBy(tenant) ? Optional.of(Problem.OWN) : Optional.empty();
    }

    public CompletableFuture<Rental> propose(Claim claim, Subdivision subdivision, UUID tenant, RentalTerms terms, UUID actor) {
        return ledger.propose(Rental.proposal(claim.id(), subdivision.id(), tenant, terms, Instant.now()), actor)
                .thenApply(proposal -> {
                    mail.notify(tenant, "aluguel.inquilino.proposta", unparsed("lugar", describe(claim, proposal)),
                            unparsed("jogador", context.names().of(claim.owner())), unparsed("preco", payments.format(terms.price())),
                            unparsed("prazo", Durations.text(terms.period())),
                            unparsed("tempo", Durations.text(settings().proposalTime())),
                            unparsed("id", String.valueOf(proposal.id())));
                    return proposal;
                });
    }

    public CompletableFuture<Void> refuse(Claim claim, Rental proposal) {
        return ledger.dropProposal(proposal).thenRun(() -> mail.notify(claim.owner(), "aluguel.dono.recusou",
                unparsed("lugar", describe(claim, proposal)), unparsed("jogador", context.names().of(proposal.tenant()))));
    }

    // Quem aluga

    /** As condições que o jogador aceitaria agora: as da proposta feita a ele ou as da oferta aberta. */
    public Optional<RentalTerms> termsFor(UUID player, Subdivision subdivision) {
        return proposal(subdivision).filter(proposal -> proposal.tenant().equals(player)).map(Rental::terms)
                .or(() -> offer(subdivision));
    }

    public Optional<Problem> checkRent(UUID player, Claim claim, Subdivision subdivision) {
        if (rental(subdivision).isPresent()) {
            return Optional.of(Problem.TAKEN);
        }
        if (termsFor(player, subdivision).isEmpty()) {
            return Optional.of(Problem.NOT_OFFERED);
        }
        if (claim.isOwnedBy(player)) {
            return Optional.of(Problem.OWN);
        }
        if (context.claims().isPledged(claim)) {
            return Optional.of(Problem.PLEDGED);
        }
        long active = of(player).stream().filter(rental -> rental.status() != RentalStatus.CLOSING).count();
        return active >= settings().maxPerPlayer() ? Optional.of(Problem.TOO_MANY) : Optional.empty();
    }

    /**
     * Onde está um baú com itens que impede o aluguel: no fim do contrato eles iriam para o
     * inquilino.
     */
    public CompletableFuture<Optional<Location>> firstFilledContainer(Claim claim, Subdivision subdivision) {
        World world = context.server().getWorld(claim.area().world());
        return world == null ? CompletableFuture.completedFuture(Optional.empty())
                : storage.firstFilled(world, subdivision.box());
    }

    /** Quem chama já usou {@link #checkRent}, {@link #firstFilledContainer} e {@link Payments#canPay}. */
    public CompletableFuture<Rental> rent(UUID player, Claim claim, Subdivision subdivision) {
        RentalTerms terms = termsFor(player, subdivision).orElseThrow();
        Rental draft = Rental.start(claim.id(), subdivision.id(), player, terms, Instant.now());
        String place = describe(claim, draft);
        return payments.pay(player, terms.upfront(), () -> ledger.start(claim, draft, (connection, rental) -> {
            RentalRepository.pay(connection, rental, place, player, claim.owner(), terms.price(), RentalPayment.Kind.RENT);
            Payouts.add(connection, claim.owner(), terms.price(), "aluguel de " + place);
            if (terms.deposit() > 0) {
                RentalRepository.pay(connection, rental, place, player, player, terms.deposit(), RentalPayment.Kind.DEPOSIT);
            }
        })).thenApply(rental -> {
            payouts.deliver();
            context.activities().record(Activity.RENT_PAID, player, claim.owner());
            mail.notify(claim.owner(), "aluguel.dono.alugou", unparsed("lugar", place),
                    unparsed("jogador", context.names().of(player)), unparsed("preco", payments.format(terms.price())));
            return rental;
        });
    }

    /** Se o inquilino pode pagar mais uma cobrança agora. */
    public Optional<Problem> checkPay(Rental rental) {
        if (rental.status() == RentalStatus.CLOSING) {
            return Optional.of(Problem.CLOSING);
        }
        if (rental.status().isLate()) {
            return Optional.empty();
        }
        Instant next = rental.paidUntil().plus(rental.terms().period());
        Instant end = rental.state().endsAt();
        if (!rental.state().renewable() && (end == null || next.isAfter(end))) {
            return Optional.of(Problem.NOT_RENEWABLE);
        }
        return next.isAfter(Instant.now().plus(rental.terms().period().multipliedBy(settings().maxAhead())))
                ? Optional.of(Problem.TOO_FAR_AHEAD) : Optional.empty();
    }

    /** Paga a próxima cobrança, ou a que está atrasada com a multa. */
    public CompletableFuture<Rental> pay(Claim claim, Rental rental) {
        String place = describe(claim, rental);
        double fine = rental.state().fine();
        return payments.pay(rental.tenant(), rental.due(), () -> ledger.save(claim, rental.paid(), (connection, paid) -> {
            RentalRepository.pay(connection, paid, place, paid.tenant(), claim.owner(), paid.price(), RentalPayment.Kind.RENEWAL);
            if (fine > 0) {
                RentalRepository.pay(connection, paid, place, paid.tenant(), claim.owner(), fine, RentalPayment.Kind.FINE);
            }
            Payouts.add(connection, claim.owner(), rental.due(), "aluguel de " + place);
        })).thenApply(paid -> {
            payouts.deliver();
            context.activities().record(Activity.RENT_PAID, paid.tenant(), claim.owner());
            return paid;
        });
    }

    /** Se o contrato deve seguir sozinho ou acabar no fim do que foi combinado. */
    public CompletableFuture<Rental> setAutomatic(Claim claim, Rental rental, boolean automatic) {
        return ledger.save(claim, rental.withAutomatic(automatic), RentalLedger.Extra.NOTHING);
    }

    /**
     * Divide o acesso do inquilino com alguém.
     *
     * @param until {@link Rental#FOREVER} vale até o fim do contrato, e {@code null} tira o acesso
     */
    public CompletableFuture<Rental> authorize(Claim claim, Rental rental, UUID guest, @Nullable Instant until) {
        return ledger.save(claim, rental.withGuest(guest, until), RentalLedger.Extra.NOTHING);
    }

    // O fim

    /** Como ficam as contas se o contrato terminar agora. */
    public Settlement settlement(Rental rental, Ending ending) {
        boolean byLandlord = ending == Ending.OWNER || ending == Ending.ADMINISTRATION;
        double held = rental.state().deposit();
        double retained = Math.min(held, rental.debt());
        return new Settlement(byLandlord ? rental.unused(Instant.now()) : 0, retained, Money.cents(held - retained));
    }

    /**
     * Termina um contrato, acerta as contas e começa a retirada dos itens.
     *
     * @return o motivo, se o dono não tem o dinheiro para devolver
     */
    public CompletableFuture<Optional<Problem>> close(Claim claim, Rental rental, Ending ending, @Nullable UUID actor) {
        if (rental.status() == RentalStatus.CLOSING) {
            return CompletableFuture.completedFuture(Optional.of(Problem.CLOSING));
        }
        Settlement planned = settlement(rental, ending);
        boolean taken = payments.take(claim.owner(), planned.refund());
        if (!taken && ending == Ending.OWNER) {
            return CompletableFuture.completedFuture(Optional.of(Problem.OWNER_CANNOT_REFUND));
        }
        Settlement settled = taken ? planned : new Settlement(0, planned.retained(), planned.returned());
        String place = describe(claim, rental);
        Rental closing = rental.closing(ending == Ending.TERM ? RentalStatus.COMPLETED : RentalStatus.CANCELLED);
        return Payments.attempt(() -> ledger.save(claim, closing, (connection, saved) -> settle(connection, saved, claim.owner(),
                place, settled, ending, actor))).handle((saved, error) -> {
            if (error != null) {
                payments.give(claim.owner(), settled.refund(), "encerramento de aluguel que falhou");
                throw new CompletionException(error);
            }
            payouts.deliver();
            announce(claim, saved, place, settled, ending);
            return Optional.<Problem>empty();
        });
    }

    private static void settle(Connection connection, Rental rental, UUID owner, String place, Settlement settled,
                               Ending ending, @Nullable UUID actor) throws SQLException {
        UUID tenant = rental.tenant();
        if (settled.refund() > 0) {
            RentalRepository.pay(connection, rental, place, owner, tenant, settled.refund(), RentalPayment.Kind.REFUND);
        }
        if (settled.retained() > 0) {
            RentalRepository.pay(connection, rental, place, tenant, owner, settled.retained(), RentalPayment.Kind.DEPOSIT_KEPT);
            Payouts.add(connection, owner, settled.retained(), "caução de " + place);
        }
        if (settled.returned() > 0) {
            RentalRepository.pay(connection, rental, place, tenant, tenant, settled.returned(), RentalPayment.Kind.DEPOSIT_RETURN);
        }
        Payouts.add(connection, tenant, Money.cents(settled.refund() + settled.returned()), "acerto de " + place);
        RentalRepository.log(connection, rental.claim(), actor, "RENTAL_CLOSING", "subterreno " + rental.subdivision()
                + "; inquilino=" + tenant + "; motivo=" + ending.name());
    }

    private void announce(Claim claim, Rental rental, String place, Settlement settled, Ending ending) {
        TagResolver about = TagResolver.resolver(unparsed("lugar", place),
                unparsed("jogador", context.names().of(rental.tenant())),
                unparsed("tempo", Durations.text(settings().withdrawal())),
                unparsed("devolvido", payments.format(settled.refund())),
                unparsed("retido", payments.format(settled.retained())),
                unparsed("caucao", payments.format(settled.returned())));
        String reason = switch (ending) {
            case TERM -> "acabou";
            case TENANT -> "saiu";
            case OWNER, ADMINISTRATION -> "cancelado";
            case UNPAID -> "sem-pagamento";
        };
        mail.notify(rental.tenant(), "aluguel.inquilino." + reason, about);
        if (rental.terms().deposit() > 0) {
            mail.notify(rental.tenant(), "aluguel.inquilino.caucao", about);
        }
        // Quem encerra pelo comando já tem a resposta dele.
        if (ending != Ending.OWNER) {
            mail.notify(claim.owner(), "aluguel.dono." + reason, about);
        }
        if (!settings().withdrawal().isZero()) {
            mail.notify(rental.tenant(), "aluguel.inquilino.retirada", about);
        }
    }

    /**
     * Acaba a retirada: guarda o que sobrou nos baús e devolve o lugar ao dono.
     *
     * @return quantas pilhas foram para o guarda-volumes
     */
    public CompletableFuture<Integer> finish(Claim claim, Rental rental, @Nullable UUID actor) {
        if (!finishing.add(rental.id())) {
            return CompletableFuture.completedFuture(0);
        }
        String place = describe(claim, rental);
        World world = context.server().getWorld(claim.area().world());
        Optional<Subdivision> subdivision = claim.subdivision(rental.subdivision());
        return ledger.lock(claim, rental)
                .thenCompose(locked -> world == null || subdivision.isEmpty() ? CompletableFuture.completedFuture(0)
                        : storage.collect(world, subdivision.get().box(), rental.tenant(), place))
                .thenCompose(stored -> {
                    RentalStatus outcome = rental.state().outcome() == RentalStatus.COMPLETED
                            ? RentalStatus.COMPLETED : RentalStatus.CANCELLED;
                    return ledger.finish(current(claim), rental, outcome, actor).thenApply(ignored -> {
                        if (outcome == RentalStatus.COMPLETED) {
                            context.activities().record(Activity.RENTAL_COMPLETED, claim.owner(), rental.tenant());
                        }
                        if (stored > 0) {
                            mail.notify(rental.tenant(), "aluguel.inquilino.guardado", unparsed("lugar", place),
                                    unparsed("quantidade", String.valueOf(stored)));
                        }
                        mail.notify(claim.owner(), "aluguel.dono.livre", unparsed("lugar", place));
                        return stored;
                    });
                }).whenComplete((stored, error) -> finishing.remove(rental.id()));
    }

    /** Termina na hora um contrato em um terreno que a administração vai mudar de dono. */
    public CompletableFuture<Void> evict(Claim claim, Rental rental, UUID actor) {
        CompletableFuture<?> closed = rental.status() == RentalStatus.CLOSING ? CompletableFuture.completedFuture(null)
                : close(claim, rental, Ending.ADMINISTRATION, actor);
        return closed.thenCompose(ignored -> finish(current(claim),
                ledger.rental(rental.subdivision()).orElseThrow(), actor)).thenAccept(stored -> { });
    }

    /** Termina todos os contratos de um terreno que a administração vai tirar do dono. */
    public CompletableFuture<Void> evictAll(Claim claim, UUID actor) {
        CompletableFuture<Void> previous = CompletableFuture.completedFuture(null);
        for (Subdivision subdivision : claim.subdivisions()) {
            Optional<Rental> rental = rental(subdivision);
            if (rental.isPresent()) {
                previous = previous.thenCompose(ignored -> evict(current(claim), rental.get(), actor));
            }
        }
        return previous;
    }

    /** A versão mais nova de um terreno que acabou de mudar. */
    private Claim current(Claim claim) {
        return context.claims().byId(claim.id()).orElse(claim);
    }

    private RentalSettings settings() {
        return context.settings().get().rental();
    }
}
