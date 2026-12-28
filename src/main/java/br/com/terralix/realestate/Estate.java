package br.com.terralix.realestate;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.visit.VisitTravel;
import br.com.terralix.teleport.TeleportService;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.event.HandlerList;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** A imobiliária por inteiro: junta as partes, carrega os dados e faz as revisões de tempos em tempos. */
public final class Estate implements Module {

    public static final String MODULE = "imobiliaria";

    /** Leilões e visitas precisam terminar na hora. */
    private static final Duration FAST = Duration.ofSeconds(1);
    private static final Duration SLOW = Duration.ofMinutes(1);

    private final Context context;
    private final Market market;
    private final Payouts payouts;
    private final SaleService sales;
    private final PropertyTaxes taxes;
    private final ListingService listings;
    private final ProposalService proposals;
    private final AuctionService auctions;
    private final FinancingService financings;
    private final Appraiser appraiser;
    private final GuidedVisits visits;

    private @Nullable BukkitTask fast;
    private @Nullable BukkitTask slow;

    public Estate(Context context, RentalService rentals, InviteService invites, Payments payments, Payouts payouts,
                  MailService mail, VisitTravel travel, TeleportService teleports, ClaimHighlights highlights) {
        this.context = context;
        this.market = new Market(context);
        this.payouts = payouts;
        this.sales = new SaleService(context, market, rentals, invites, payments, payouts, mail);
        this.taxes = new PropertyTaxes(context, market, payments, mail);
        this.listings = new ListingService(context, market, sales, taxes, payments, mail);
        this.proposals = new ProposalService(context, market, sales, payments, mail);
        this.auctions = new AuctionService(context, market, sales, listings, payments, payouts, mail);
        this.financings = new FinancingService(context, market, rentals.storage(), payments, payouts, mail);
        this.appraiser = new Appraiser(context, market);
        this.visits = new GuidedVisits(context, market, travel, teleports, highlights);
    }

    @Override
    public String id() {
        return MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        market.activate();
        visits.activate();
        context.listen(visits);
        fast = context.tasks().repeat(FAST, () -> {
            Instant now = Instant.now();
            auctions.review(now);
            visits.review(now);
        });
        slow = context.tasks().repeat(SLOW, () -> {
            Instant now = Instant.now();
            listings.clean();
            proposals.review(now);
            financings.review(now, SLOW);
            taxes.review(now);
            payouts.deliver();
        });
    }

    @Override
    public void disable() {
        for (BukkitTask task : new @Nullable BukkitTask[] {fast, slow}) {
            if (task != null) {
                task.cancel();
            }
        }
        fast = null;
        slow = null;
        HandlerList.unregisterAll(visits);
        visits.deactivate();
        financings.clear();
        market.deactivate();
    }

    public SaleService sales() {
        return sales;
    }

    public ListingService listings() {
        return listings;
    }

    public ProposalService proposals() {
        return proposals;
    }

    public AuctionService auctions() {
        return auctions;
    }

    public FinancingService financings() {
        return financings;
    }

    public Appraiser appraiser() {
        return appraiser;
    }

    public PropertyTaxes taxes() {
        return taxes;
    }

    public GuidedVisits visits() {
        return visits;
    }

    /** Encerra leilões e parcelas de um terreno que a administração vai tirar do dono, e devolve os lances. */
    public CompletableFuture<Void> release(Claim claim, UUID admin) {
        Optional<Auction> auction = auctions.of(claim);
        Optional<Financing> financing = financings.of(claim);
        CompletableFuture<Void> done = auction.isPresent() ? auctions.cancel(auction.get(), admin)
                : CompletableFuture.completedFuture(null);
        return financing.isEmpty() ? done : done.thenCompose(ignored -> financings.cancel(financing.get()));
    }
}
