package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.storage.Sql;
import br.com.terralix.storage.SqlWork;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * Leilões. O plugin guarda o lance máximo de quem está ganhando, então o vencedor sempre pode pagar. O
 * dinheiro de quem é superado volta na mesma hora. Usado na thread principal.
 */
public final class AuctionService {

    /** Um lance do histórico, com a hora. */
    public record PastBid(UUID player, double amount, Instant at) {
    }

    private final Context context;
    private final Market market;
    private final SaleService sales;
    private final ListingService listings;
    private final Payments payments;
    private final Payouts payouts;
    private final MailService mail;

    AuctionService(Context context, Market market, SaleService sales, ListingService listings, Payments payments,
                   Payouts payouts, MailService mail) {
        this.context = context;
        this.market = market;
        this.sales = sales;
        this.listings = listings;
        this.payments = payments;
        this.payouts = payouts;
        this.mail = mail;
    }

    public Optional<Auction> of(Claim claim) {
        return Optional.ofNullable(market.auctions.get(claim.id()));
    }

    /** O menor aumento que um leilão com este lance inicial pode ter. */
    public double minimumIncrement(double start) {
        return Math.max(0.01, Money.percent(start, market.settings().auctions().increment()));
    }

    /** O que impede um leilão é o mesmo que impede um anúncio. O terreno para de mudar até o fim. */
    public CompletableFuture<Auction> open(Claim claim, UUID actor, double start, double increment, double reserve,
                                           Duration duration) {
        Listing listing = listings.of(claim).map(old -> old.withPrice(start)).orElseGet(() -> Listing.of(claim.id(),
                claim.owner(), start, market.settings().categories().keySet().iterator().next()));
        Auction draft = Auction.open(claim.id(), claim.owner(), start, increment, reserve, Instant.now().plus(duration));
        List<Proposal> refused = market.proposals(claim.id());
        return market.change(claim, connection -> {
            // As propostas eram pelo preço de antes.
            EstateRepository.withdraw(connection, claim.id());
            EstateRepository.save(connection, listing);
            EstateRepository.log(connection, claim.id(), actor, "AUCTION_OPENED", "lance inicial=" + start + "; aumento="
                    + increment + "; reserva=" + reserve + "; duração=" + Durations.text(duration));
            return EstateRepository.insert(connection, draft);
        }).thenApply(auction -> {
            market.withdraw(claim.id());
            market.listings.put(claim.id(), listing);
            market.put(auction);
            refused.forEach(proposal -> mail.notify(proposal.buyer(), "imobiliaria.aviso.foi-a-leilao",
                    about(claim, auction)));
            if (market.settings().auctions().announce()) {
                context.server().getOnlinePlayers().forEach(player -> context.messages().get().send(player,
                        "imobiliaria.leilao.comecou", about(claim, auction)));
            }
            return auction;
        });
    }

    /** @param maximum até onde o plugin cobre os lances dos outros */
    public Optional<Problem> checkBid(Claim claim, Auction auction, UUID player, double amount, double maximum) {
        if (claim.isOwnedBy(player)) {
            return Optional.of(Problem.OWN);
        }
        if (!auction.endsAt().isAfter(Instant.now())) {
            return Optional.of(Problem.NO_AUCTION);
        }
        if (auction.isLedBy(player) ? maximum <= auction.held() : amount < auction.minimumBid() || maximum < amount) {
            return Optional.of(Problem.LOW_BID);
        }
        return sales.checkRoom(player, claim);
    }

    /** Quanto o jogador precisa ter para dar um lance: o máximo, menos o que o plugin já guarda dele. */
    public static double cost(Auction auction, UUID player, double maximum) {
        return Money.cents(auction.isLedBy(player) ? maximum - auction.held() : maximum);
    }

    /** Quem chama já usou {@link #checkBid} e {@link Payments#canPay}. */
    public CompletableFuture<Auction> bid(Claim claim, Auction auction, UUID player, double amount, double maximum) {
        Auction.Result result = auction.bid(player, amount, maximum, Instant.now(), market.settings().auctions().extension());
        UUID outbid = result.refund() > 0 ? auction.leader() : null;
        return payments.pay(player, result.charge(), () -> market.change(claim, connection -> {
            EstateRepository.save(connection, result);
            if (outbid != null) {
                Payouts.add(connection, outbid, result.refund(), "lance superado no leilão de " + claim.name());
            }
            return result.auction();
        })).thenApply(saved -> {
            market.put(saved);
            payouts.deliver();
            TagResolver about = about(claim, saved);
            if (outbid != null) {
                mail.notify(outbid, "imobiliaria.aviso.superado", about, unparsed("devolvido", payments.format(result.refund())));
            }
            if (!result.bids().isEmpty()) {
                tellSeller(claim, "imobiliaria.aviso.lance", about, unparsed("jogador", context.names().of(player)));
                if (saved.endsAt().isAfter(auction.endsAt())) {
                    context.logFailure(bidders(saved).thenAccept(all -> all.stream().map(context.server()::getPlayer)
                            .filter(Objects::nonNull).forEach(bidder -> context.messages().get().send(bidder,
                                    "imobiliaria.leilao.prorrogado", about))), "Falha ao avisar os lances do leilão " + saved.id() + ".");
                }
            }
            return saved;
        });
    }

    /** Um aviso que não vale uma carta: só para quem está no servidor. */
    private void tellSeller(Claim claim, String key, TagResolver... about) {
        Player owner = context.server().getPlayer(claim.owner());
        if (owner != null) {
            context.messages().get().send(owner, key, about);
        }
    }

    private CompletableFuture<List<UUID>> bidders(Auction auction) {
        return context.read(connection -> Sql.list(connection, "SELECT DISTINCT player_uuid FROM property_bids WHERE auction_id = ?",
                row -> UUID.fromString(row.getString(1)), auction.id()));
    }

    /** Os lances de um leilão, do mais novo para o mais antigo. */
    public CompletableFuture<List<PastBid>> bids(Auction auction, int limit) {
        return context.read(connection -> Sql.list(connection, "SELECT player_uuid, amount, created_at FROM property_bids "
                        + "WHERE auction_id = ? ORDER BY id DESC LIMIT ?", row -> new PastBid(UUID.fromString(row.getString(1)),
                        row.getDouble(2), Instant.ofEpochMilli(row.getLong(3))), auction.id(), limit));
    }

    // O fim

    /** Termina os leilões vencidos. */
    void review(Instant now) {
        for (Auction auction : List.copyOf(market.auctions.values())) {
            Claim claim = context.claims().byId(auction.claim()).filter(c -> c.isOwnedBy(auction.seller())).orElse(null);
            if (claim == null || market.listing(auction.claim()).isEmpty()) {
                Market.ignoreBusy(context, cancel(auction, null), "Falha ao cancelar o leilão " + auction.id() + ".");
            } else if (!auction.endsAt().isAfter(now)) {
                Market.ignoreBusy(context, auction.reachesReserve() ? sell(claim, auction) : close(claim, auction),
                        "Falha ao terminar o leilão " + auction.id() + ".");
            }
        }
    }

    private CompletableFuture<?> sell(Claim claim, Auction auction) {
        UUID winner = Objects.requireNonNull(auction.leader());
        TagResolver about = about(claim, auction);
        double change = Money.cents(auction.held() - auction.price());
        return sales.transfer(winner, claim, auction.price(), auction.price(), Sale.Kind.AUCTION, (connection, sale) -> {
            EstateRepository.finishAuction(connection, auction.id(), "SOLD");
            Payouts.add(connection, winner, change, "sobra do lance máximo no leilão de " + claim.name());
        }).thenAccept(sale -> {
            market.removeAuction(claim.id());
            payouts.deliver();
            mail.notify(winner, "imobiliaria.aviso.ganhou-leilao", about, unparsed("devolvido", payments.format(change)),
                    unparsed("venda", String.valueOf(sale.id())));
        });
    }

    private CompletableFuture<?> close(Claim claim, Auction auction) {
        return finish(claim, auction, "UNSOLD", null).thenRun(() -> {
            TagResolver about = about(claim, auction);
            mail.notify(claim.owner(), auction.leader() == null ? "imobiliaria.aviso.leilao-sem-lances"
                    : "imobiliaria.aviso.leilao-sem-reserva", about);
            if (auction.leader() != null) {
                mail.notify(auction.leader(), "imobiliaria.aviso.reserva-nao-atingida", about,
                        unparsed("devolvido", payments.format(auction.held())));
            }
        });
    }

    /** O dono só cancela enquanto não há lances; a administração, sempre. O dinheiro guardado volta. */
    public CompletableFuture<Void> cancel(Auction auction, @Nullable UUID actor) {
        Claim claim = context.claims().byId(auction.claim()).orElse(null);
        return finish(claim, auction, "CANCELLED", actor).thenRun(() -> {
            if (auction.leader() != null) {
                mail.notify(auction.leader(), "imobiliaria.aviso.leilao-cancelado",
                        unparsed("titulo", claim == null ? "#" + auction.claim() : title(claim)),
                        unparsed("devolvido", payments.format(auction.held())));
            }
        });
    }

    /** @param claim {@code null} se o terreno não existe mais */
    private CompletableFuture<Void> finish(@Nullable Claim claim, Auction auction, String status, @Nullable UUID actor) {
        SqlWork<Void> saving = connection -> {
            EstateRepository.finishAuction(connection, auction.id(), status);
            EstateRepository.withdraw(connection, auction.claim());
            if (auction.leader() != null) {
                Payouts.add(connection, auction.leader(), auction.held(), "lance no leilão que não vendeu");
            }
            EstateRepository.log(connection, auction.claim(), actor, "AUCTION_" + status, "leilão=" + auction.id());
            return null;
        };
        return (claim == null ? context.write(saving) : market.change(claim, saving)).thenRun(() -> {
            market.withdraw(auction.claim());
            market.removeAuction(auction.claim());
            payouts.deliver();
        });
    }

    private String title(Claim claim) {
        return listings.of(claim).map(listing -> ListingService.title(claim, listing)).orElse(claim.name());
    }

    private TagResolver about(Claim claim, Auction auction) {
        return TagResolver.resolver(unparsed("titulo", title(claim)), unparsed("terreno", claim.name()),
                unparsed("id", String.valueOf(claim.id())), unparsed("preco",
                        payments.format(auction.leader() == null ? auction.start() : auction.price())),
                unparsed("minimo", payments.format(auction.minimumBid())),
                unparsed("tempo", Durations.text(Duration.between(Instant.now(), auction.endsAt()))));
    }
}
