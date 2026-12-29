package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Money;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jspecify.annotations.Nullable;

/**
 * O único caminho por onde um terreno é vendido, seja por compra, proposta, leilão ou em parcelas. A troca
 * de dono, o pagamento e o histórico são gravados juntos. Usado na thread principal.
 */
public final class SaleService {

    /** Algo gravado junto com a venda, como o fim do leilão que deu origem a ela. */
    @FunctionalInterface
    interface Extra {

        Extra NOTHING = (connection, sale) -> { };

        void run(Connection connection, Sale sale) throws SQLException;
    }

    /** @param received quanto vai para quem vendeu */
    private record Sold(Sale sale, Claim claim, double received) {
    }

    private final Context context;
    private final Market market;
    private final RentalService rentals;
    private final InviteService invites;
    private final Payments payments;
    private final Payouts payouts;
    private final MailService mail;

    SaleService(Context context, Market market, RentalService rentals, InviteService invites, Payments payments,
                Payouts payouts, MailService mail) {
        this.context = context;
        this.market = market;
        this.rentals = rentals;
        this.invites = invites;
        this.payments = payments;
        this.payouts = payouts;
        this.mail = mail;
    }

    /** Se um anúncio ainda pode virar uma venda para {@code buyer}, seja qual for o preço. */
    public Optional<Problem> check(UUID buyer, Claim claim) {
        if (market.listing(claim.id()).isEmpty()) {
            return Optional.of(Problem.NOT_LISTED);
        }
        if (claim.isOwnedBy(buyer)) {
            return Optional.of(Problem.OWN);
        }
        return checkSellable(claim).or(() -> checkRoom(buyer, claim));
    }

    /** O que impede o terreno de trocar de dono agora. */
    Optional<Problem> checkSellable(Claim claim) {
        if (market.auctions.containsKey(claim.id())) {
            return Optional.of(Problem.IN_AUCTION);
        }
        if (context.claims().isPledged(claim)) {
            return Optional.of(Problem.PLEDGED);
        }
        return rentals.hasRentals(claim) ? Optional.of(Problem.RENTED) : Optional.empty();
    }

    Optional<Problem> checkRoom(UUID buyer, Claim claim) {
        return context.claims().checkRoom(buyer, claim).map(problem -> switch (problem) {
            case OVER_BALANCE -> Problem.OVER_BALANCE;
            default -> Problem.TOO_MANY_CLAIMS;
        });
    }

    /** Compra à vista. Quem chama já usou {@link #check} e {@link Payments#canPay}. */
    public CompletableFuture<Sale> buy(UUID buyer, Claim claim, Listing listing) {
        return charge(buyer, claim, listing.price(), Sale.Kind.DIRECT, Extra.NOTHING);
    }

    /** Cobra o comprador e vende. O dinheiro volta se a venda falhar. */
    CompletableFuture<Sale> charge(UUID buyer, Claim claim, double price, Sale.Kind kind, Extra extra) {
        return payments.pay(buyer, price, () -> save(buyer, claim, price, price, kind, extra)).thenApply(this::conclude);
    }

    /** Compra em parcelas: cobra só a entrada, e o terreno fica como garantia do resto. */
    public CompletableFuture<Sale> finance(UUID buyer, Claim claim, Listing listing, Plan plan) {
        double down = plan.downPayment(listing.price());
        int tax = market.settings().saleTax();
        AtomicReference<@Nullable Financing> saved = new AtomicReference<>();
        return payments.pay(buyer, down, () -> save(buyer, claim, plan.total(listing.price()), down, Sale.Kind.FINANCED,
                (connection, sale) -> saved.set(EstateRepository.insert(connection, new Financing(0, sale.id(), claim.id(),
                        listing.seller(), buyer, listing.official(), plan.installment(listing.price()), plan.installments(), 0,
                        plan.days(), Instant.now().plus(Duration.ofDays(plan.days())), Duration.ZERO, tax)))))
                .thenApply(sold -> {
                    Financing financing = saved.get();
                    if (financing != null) {
                        market.put(financing);
                    }
                    return conclude(sold);
                });
    }

    /**
     * Passa o terreno a quem já pagou.
     *
     * @param price o preço todo
     * @param paid  quanto do preço já foi pago e deve ser entregue agora
     */
    CompletableFuture<Sale> transfer(UUID buyer, Claim claim, double price, double paid, Sale.Kind kind, Extra extra) {
        return save(buyer, claim, price, paid, kind, extra).thenApply(this::conclude);
    }

    private CompletableFuture<Sold> save(UUID buyer, Claim claim, double price, double paid, Sale.Kind kind, Extra extra) {
        Listing listing = market.listing(claim.id()).orElseThrow();
        int tax = listing.official() ? 0 : market.settings().saleTax();
        Sale draft = new Sale(0, claim.id(), claim.name(), claim.area(), claim.owner(), buyer, listing.official(), kind, price,
                Money.percent(price, tax), Instant.now());
        return context.claims().sell(claim, buyer, buyer, connection -> {
            Sale sale = EstateRepository.insert(connection, draft);
            extra.run(connection, sale);
            EstateRepository.close(connection, claim.id());
            RentalService.clearOffers(connection, claim.id());
            if (!listing.official()) {
                paySeller(connection, claim.owner(), claim.name(), paid, tax);
            }
            EstateRepository.log(connection, claim.id(), buyer, "CLAIM_SOLD", "venda=" + sale.id() + "; de=" + claim.owner()
                    + "; preço=" + price + "; tipo=" + kind);
            return new Sold(sale, claim, listing.official() ? 0 : afterTax(paid, tax));
        });
    }

    /** O que vem depois de a venda estar no banco. Um erro aqui não desfaz a venda nem devolve o dinheiro. */
    private Sale conclude(Sold sold) {
        Sale sale = sold.sale();
        market.sales.add(sale);
        Collection<Proposal> refused = market.close(sale.claim());
        rentals.forgetOffers(sold.claim());
        invites.forget(sale.claim());
        payouts.deliver();
        announce(sale, sold.received(), refused);
        return sale;
    }

    /** O imposto sai de circulação, e o resto espera a entrega na mesma transação da venda. */
    static void paySeller(Connection connection, UUID seller, String place, double amount, int tax) throws SQLException {
        Payouts.add(connection, seller, afterTax(amount, tax), "venda de " + place);
    }

    private static double afterTax(double amount, int tax) {
        return Money.cents(amount - Money.percent(amount, tax));
    }

    private void announce(Sale sale, double received, Collection<Proposal> refused) {
        TagResolver about = TagResolver.resolver(unparsed("terreno", sale.place()),
                unparsed("jogador", context.names().of(sale.buyer())), unparsed("preco", payments.format(sale.price())),
                unparsed("recebido", payments.format(received)),
                unparsed("id", String.valueOf(sale.id())));
        mail.notify(sale.seller(), "imobiliaria.aviso.vendeu", about);
        refused.stream().map(Proposal::buyer).filter(buyer -> !buyer.equals(sale.buyer())).distinct().forEach(buyer ->
                mail.notify(buyer, "imobiliaria.aviso.vendido-a-outro", about));
        if (!sale.official()) {
            context.activities().record(Activity.CLAIM_TRANSFERRED, sale.seller(), sale.buyer());
        }
    }

    // Histórico

    public Optional<Sale> sale(long id) {
        return market.sales.stream().filter(sale -> sale.id() == id).findFirst();
    }

    /** As vendas em que o jogador comprou ou vendeu, da mais nova para a mais antiga. */
    public List<Sale> of(UUID player) {
        return market.sales.stream().filter(sale -> sale.involves(player))
                .sorted(Comparator.comparingLong(Sale::id).reversed()).toList();
    }

    /** As vendas de um terreno, da mais antiga para a mais nova. */
    public List<Sale> history(long claim) {
        return market.sales.stream().filter(sale -> sale.claim() == claim).toList();
    }

    /** As vendas entre dois momentos. */
    public List<Sale> between(Instant from, Instant to) {
        return market.sales.stream().filter(sale -> !sale.soldAt().isBefore(from) && sale.soldAt().isBefore(to)).toList();
    }
}
