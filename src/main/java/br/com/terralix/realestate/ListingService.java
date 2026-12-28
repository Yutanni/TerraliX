package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.social.mail.MailService;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import org.bukkit.Location;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/** Os anúncios e o catálogo. Usado na thread principal. */
public final class ListingService {

    public static final int MAX_TITLE_LENGTH = 40;
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    public enum Order {
        NOVOS, PRECO, CAROS, TAMANHO, BLOCO;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Order> byId(String id) {
            return Arrays.stream(values()).filter(order -> order.id().equalsIgnoreCase(id)).findFirst();
        }
    }

    /** Dois limites, que também valem. */
    public record Range(double from, double to) {

        public static final Range ANY = new Range(0, Double.MAX_VALUE);

        boolean contains(double value) {
            return value >= from && value <= to;
        }
    }

    /**
     * Uma pesquisa no catálogo. Textos vazios e valores nulos não filtram.
     *
     * @param near     só o que está a até {@code distance} blocos daqui
     * @param auctions se procura leilões em vez de vendas diretas
     */
    public record Query(String text, String owner, String category, String world, Range price, Range blocks,
                        @Nullable Location near, int distance, boolean auctions, boolean financed, Order order) {

        public static final Query ALL = new Query("", "", "", "", Range.ANY, Range.ANY, null, 0, false, false, Order.NOVOS);

        public Query withText(String newText) {
            return new Query(newText, owner, category, world, price, blocks, near, distance, auctions, financed, order);
        }

        public Query withCategory(String newCategory) {
            return new Query(text, owner, newCategory, world, price, blocks, near, distance, auctions, financed, order);
        }

        public Query withOrder(Order newOrder) {
            return new Query(text, owner, category, world, price, blocks, near, distance, auctions, financed, newOrder);
        }

        public Query inAuction() {
            return new Query(text, owner, category, world, price, blocks, near, distance, true, financed, order);
        }
    }

    /** Um anúncio com o terreno dele. */
    public record Offer(Claim claim, Listing listing) {
    }

    private final Context context;
    private final Market market;
    private final SaleService sales;
    private final PropertyTaxes taxes;
    private final Payments payments;
    private final MailService mail;

    ListingService(Context context, Market market, SaleService sales, PropertyTaxes taxes, Payments payments,
                   MailService mail) {
        this.context = context;
        this.market = market;
        this.sales = sales;
        this.taxes = taxes;
        this.payments = payments;
        this.mail = mail;
    }

    public Optional<Listing> of(Claim claim) {
        return market.listing(claim.id());
    }

    /** Um anúncio de venda direta ou de leilão, pelo id do terreno. */
    public Optional<Offer> offer(long claim) {
        return market.listing(claim).flatMap(listing -> context.claims().byId(claim).map(c -> new Offer(c, listing)));
    }

    public boolean isInAuction(Claim claim) {
        return market.auctions.containsKey(claim.id());
    }

    /** O nome que o anúncio mostra. */
    public static String title(Claim claim, Listing listing) {
        return listing.title().isEmpty() ? claim.name() : listing.title();
    }

    /** O nome de uma categoria, ou o id se a administração a tirou do config.yml. */
    public String categoryName(String id) {
        return market.settings().categories().getOrDefault(id, id);
    }

    // Procurar

    /** Os anúncios em destaque vêm primeiro. */
    public List<Offer> search(Query query) {
        return market.listings.keySet().stream().map(this::offer).flatMap(Optional::stream)
                .filter(offer -> isInAuction(offer.claim()) == query.auctions())
                .filter(offer -> query.category().isEmpty() || offer.listing().category().equals(query.category()))
                .filter(offer -> query.price().contains(price(offer)))
                .filter(offer -> query.blocks().contains(offer.claim().area().blocks()))
                .filter(offer -> !query.financed() || offer.listing().plan() != null)
                .filter(offer -> matches(offer, query))
                .sorted(Comparator.comparing((Offer offer) -> !offer.listing().isFeatured()).thenComparing(comparator(query.order()))
                        .thenComparing(offer -> offer.claim().id()))
                .toList();
    }

    private boolean matches(Offer offer, Query query) {
        Location near = query.near();
        World world = context.server().getWorld(offer.claim().area().world());
        return (contains(title(offer.claim(), offer.listing()), query.text()) || contains(offer.claim().name(), query.text()))
                && (query.owner().isEmpty() || contains(context.names().of(offer.claim().owner()), query.owner()))
                && (query.world().isEmpty() || world != null && world.getName().equalsIgnoreCase(query.world()))
                && (near == null || near.getWorld().equals(world)
                && Appraiser.distance(offer.claim().area(), near.getX(), near.getZ()) <= query.distance());
    }

    private static boolean contains(String text, String part) {
        return part.isEmpty() || text.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT));
    }

    private Comparator<Offer> comparator(Order order) {
        return switch (order) {
            case NOVOS -> Comparator.<Offer, Instant>comparing(offer -> offer.listing().createdAt()).reversed();
            case PRECO -> Comparator.comparingDouble(this::price);
            case CAROS -> Comparator.comparingDouble(this::price).reversed();
            case TAMANHO -> Comparator.<Offer>comparingLong(offer -> offer.claim().area().blocks()).reversed();
            case BLOCO -> Comparator.comparingDouble(offer -> price(offer) / offer.claim().area().blocks());
        };
    }

    /** O preço pedido ou, em um leilão, o do próximo lance. */
    public double price(Offer offer) {
        Auction auction = market.auctions.get(offer.claim().id());
        return auction == null ? offer.listing().price() : auction.minimumBid();
    }

    public List<Offer> of(UUID player) {
        return market.listings.keySet().stream().map(this::offer).flatMap(Optional::stream)
                .filter(offer -> offer.claim().isOwnedBy(player))
                .sorted(Comparator.comparingLong(offer -> offer.claim().id())).toList();
    }

    // Anunciar

    public Optional<Problem> checkAnnounce(Claim claim) {
        Optional<Problem> problem = sales.checkSellable(claim);
        if (problem.isPresent()) {
            return problem;
        }
        if (taxes.debt(claim.owner()) > 0) {
            return Optional.of(Problem.IN_DEBT);
        }
        if (of(claim).isEmpty() && market.listings.values().stream().filter(listing -> listing.seller().equals(claim.owner()))
                .count() >= market.settings().listingsPerPlayer()) {
            return Optional.of(Problem.TOO_MANY_LISTINGS);
        }
        return Optional.empty();
    }

    /** Cria o anúncio ou muda o preço dele. */
    public CompletableFuture<Listing> announce(Claim claim, UUID actor, double price) {
        Optional<Listing> old = of(claim);
        Listing listing = old.map(current -> current.withPrice(price)).orElseGet(() -> Listing.of(claim.id(), claim.owner(),
                price, market.settings().categories().keySet().iterator().next()));
        return save(claim, listing, actor, "LISTING_SAVED").thenApply(saved -> {
            if (old.isPresent() && price < old.get().price()) {
                market.favorites.forEach((player, claims) -> {
                    if (claims.contains(claim.id())) {
                        mail.notify(player, "imobiliaria.aviso.baixou", unparsed("titulo", title(claim, saved)),
                                unparsed("preco", payments.format(price)), unparsed("antes", payments.format(old.get().price())),
                                unparsed("id", String.valueOf(claim.id())));
                    }
                });
            }
            return saved;
        });
    }

    public CompletableFuture<Listing> edit(Claim claim, UUID actor, UnaryOperator<Listing> change) {
        return save(claim, change.apply(of(claim).orElseThrow()), actor, "LISTING_CHANGED");
    }

    private CompletableFuture<Listing> save(Claim claim, Listing listing, UUID actor, String action) {
        return market.change(claim, connection -> {
            EstateRepository.save(connection, listing);
            EstateRepository.log(connection, claim.id(), actor, action, "preço=" + listing.price() + "; título=" + listing.title());
            return listing;
        }).thenApply(saved -> {
            market.listings.put(claim.id(), saved);
            return saved;
        });
    }

    /** Põe o anúncio na frente dos outros. Quem já está em destaque ganha mais tempo. */
    public CompletableFuture<Listing> feature(Claim claim, UUID payer) {
        Listing listing = of(claim).orElseThrow();
        Instant from = listing.isFeatured() ? listing.featuredUntil() : Instant.now();
        return payments.pay(payer, market.settings().featured().price(), () -> save(claim,
                listing.featuredUntil(from.plus(market.settings().featured().duration())), payer, "LISTING_FEATURED"));
    }

    /** Quem tinha uma proposta em aberto é avisado. */
    public CompletableFuture<Void> withdraw(Claim claim, UUID actor) {
        String title = of(claim).map(listing -> title(claim, listing)).orElse(claim.name());
        return market.change(claim, connection -> {
            EstateRepository.withdraw(connection, claim.id());
            EstateRepository.log(connection, claim.id(), actor, "LISTING_WITHDRAWN", title);
            return (Void) null;
        }).thenRun(() -> tellWithdrawn(title, market.withdraw(claim.id())));
    }

    private void tellWithdrawn(String title, Collection<Proposal> refused) {
        refused.forEach(proposal -> mail.notify(proposal.buyer(), "imobiliaria.aviso.saiu-do-mercado", unparsed("titulo", title)));
    }

    /** Tira os anúncios de terrenos que sumiram ou mudaram de dono por outro caminho. */
    void clean() {
        for (Listing listing : List.copyOf(market.listings.values())) {
            if (market.listing(listing.claim()).isEmpty()) {
                context.logFailure(context.write(connection -> {
                    EstateRepository.withdraw(connection, listing.claim());
                    return (Void) null;
                }).thenRun(() -> tellWithdrawn(listing.title().isEmpty() ? "#" + listing.claim() : listing.title(),
                        market.withdraw(listing.claim()))), "Falha ao tirar o anúncio do terreno " + listing.claim() + ".");
            }
        }
    }

    // Favoritos

    public boolean isFavorite(UUID player, Claim claim) {
        return market.favoritesOf(player).contains(claim.id());
    }

    public List<Offer> favorites(UUID player) {
        return market.favoritesOf(player).stream().map(this::offer).flatMap(Optional::stream)
                .sorted(Comparator.comparingLong(offer -> offer.claim().id())).toList();
    }

    /** @return se o anúncio passou a ser um favorito */
    public CompletableFuture<Boolean> toggleFavorite(UUID player, Claim claim) {
        boolean add = !isFavorite(player, claim);
        return context.write(connection -> {
            EstateRepository.setFavorite(connection, player, claim.id(), add);
            return add;
        }).thenApply(added -> {
            if (added) {
                market.favoritesOf(player).add(claim.id());
            } else {
                market.favoritesOf(player).remove(claim.id());
            }
            return added;
        });
    }
}
