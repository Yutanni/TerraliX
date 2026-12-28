package br.com.terralix.commands;

import static br.com.terralix.commands.EstateDesk.amount;
import static br.com.terralix.commands.EstateDesk.number;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.claims.subdivision.SubdivisionService;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.config.Language;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.realestate.Appraiser;
import br.com.terralix.realestate.Auction;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.Listing;
import br.com.terralix.realestate.ListingService;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.realestate.ListingService.Order;
import br.com.terralix.realestate.ListingService.Query;
import br.com.terralix.realestate.ListingService.Range;
import br.com.terralix.realestate.Plan;
import br.com.terralix.realestate.Problem;
import br.com.terralix.realestate.Sale;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Place;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** {@code /terreno imobiliaria}: anúncios, catálogo, compra, visitas e histórico. */
public final class EstateCommands implements CommandGroup {

    private static final String CLEAR = "limpar";
    private static final int MARKET_DAYS = 30;
    private static final List<String> FILTERS = List.of("texto", "dono", "categoria", "mundo", "preco", "tamanho", "perto",
            "tipo", "parcelado", "ordem");
    private static final Pattern RANGE = Pattern.compile("(\\d{1,12})?(\\.\\.)?(\\d{1,12})?");

    private final EstateDesk desk;
    private final EstateText text;
    private final CommandSupport support;
    private final Context context;
    private final Estate estate;
    private final Payments payments;
    private final RentalService rentals;
    private final SubdivisionService subdivisions;
    private final EstateDeals deals;

    public EstateCommands(CommandSupport support, Context context, Estate estate, Payments payments, RentalService rentals,
                          SubdivisionService subdivisions, EstateText text) {
        this.desk = new EstateDesk(support, context, estate, payments, text);
        this.text = text;
        this.support = support;
        this.context = context;
        this.estate = estate;
        this.payments = payments;
        this.rentals = rentals;
        this.subdivisions = subdivisions;
        this.deals = new EstateDeals(desk);
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        LiteralArgumentBuilder<CommandSourceStack> root = desk.node("imobiliaria", this::overview);
        Stream.of(listingNodes(), marketNodes(), deals.nodes()).flatMap(List::stream).forEach(root::then);
        return List.of(root);
    }

    private List<LiteralArgumentBuilder<CommandSourceStack>> listingNodes() {
        return List.of(
                desk.usage("vender", "<preço>").then(amount("preco").executes(desk.run((p, c) -> announce(p, amount(c, "preco"))))),
                text("titulo", ListingService.MAX_TITLE_LENGTH, Listing::withTitle),
                text("descricao", ListingService.MAX_DESCRIPTION_LENGTH, Listing::withDescription),
                desk.usage("categoria", "<categoria>").then(argument("categoria", word())
                        .suggests((c, builder) -> {
                            desk.settings().categories().keySet().stream()
                                    .filter(id -> CommandSupport.startsWith(id, builder.getRemaining())).forEach(builder::suggest);
                            return builder.buildFuture();
                        }).executes(desk.run((p, c) -> setCategory(p, getString(c, "categoria").toLowerCase(Locale.ROOT))))),
                desk.usage("negociar", "<sim|nao>").then(desk.yesOrNo((p, yes) -> edit(p, listing -> listing.withNegotiable(yes)))),
                desk.usage("parcelar", "<entrada %> <parcelas> <dias entre elas> [juros %] | nao")
                        .then(literal("nao").executes(desk.run((p, c) -> edit(p, listing -> listing.withPlan(null)))))
                        .then(argument("entrada", integer(0, 100)).then(argument("parcelas", integer(1)).then(argument("dias", integer(1, 365))
                                .executes(desk.run((p, c) -> setPlan(p, new Plan(getInteger(c, "entrada"), getInteger(c, "parcelas"),
                                        getInteger(c, "dias"), 0))))
                                .then(argument("juros", integer(0)).executes(desk.run((p, c) -> setPlan(p, new Plan(
                                        getInteger(c, "entrada"), getInteger(c, "parcelas"), getInteger(c, "dias"),
                                        getInteger(c, "juros"))))))))),
                desk.node("ponto", this::addPoint)
                        .then(literal(CLEAR).executes(desk.run((p, c) -> edit(p, listing -> listing.withPoints(List.of()))))),
                desk.node("destacar", this::askToFeature),
                desk.usage("servidor", Permissions.ADMIN_ESTATE, "<sim|nao>").then(desk.yesOrNo(this::setOfficial)),
                desk.node("retirar", this::withdraw),
                desk.pages("anuncios", (p, page) -> sendOffers(p, estate.listings().of(p.getUniqueId()), page,
                        "anuncios.titulo", next -> EstateDesk.ROOT + "anuncios " + next)),
                desk.usage("alugar", "<preço> <prazo> [cobranças] [caução]").then(argument("condicoes", greedyString())
                        .executes(desk.run((p, c) -> offerToRent(p, getString(c, "condicoes"))))));
    }

    private List<LiteralArgumentBuilder<CommandSourceStack>> marketNodes() {
        return List.of(
                desk.pages("listar", (p, page) -> search(p, "pagina:" + page)),
                desk.node("buscar", p -> search(p, "")).then(Filters.argument(FILTERS, this::options)
                        .executes(desk.run((p, c) -> search(p, getString(c, "filtros"))))),
                desk.usage("ver", "<número>").then(desk.offer(this::show)),
                desk.usage("comprar", "<número> [parcelado]").then(desk.offer(this::askToBuy)
                        .then(literal("parcelado").executes(desk.run((p, c) ->
                                desk.withOffer(p, getLong(c, "id"), offer -> askToFinance(p, offer)))))),
                desk.node("confirmar", desk::confirm),
                desk.usage("visitar", "<número> [ponto]").then(desk.offer((p, offer) -> estate.visits().start(p, offer, 0))
                        .then(argument("ponto", integer(1)).executes(desk.run((p, c) -> desk.withOffer(p, getLong(c, "id"),
                                offer -> estate.visits().start(p, offer, getInteger(c, "ponto"))))))),
                desk.node("voltar", p -> {
                    if (!estate.visits().stop(p)) {
                        desk.send(p, "visita.nenhuma");
                    }
                }),
                desk.usage("favoritar", "<número>").then(desk.offer(this::toggleFavorite)),
                desk.pages("favoritos", (p, page) -> sendOffers(p, estate.listings().favorites(p.getUniqueId()), page,
                        "favoritos.titulo", next -> EstateDesk.ROOT + "favoritos " + next)),
                desk.pages("historico", this::history),
                desk.usage("contrato", "<venda> [livro]").then(number("venda")
                        .executes(desk.run((p, c) -> withSale(p, getLong(c, "venda"), sale -> p.openBook(contract().book(sale)))))
                        .then(literal("livro").executes(desk.run((p, c) -> withSale(p, getLong(c, "venda"), sale -> giveBook(p, sale)))))),
                desk.node("avaliacao", p -> support.claimHere(p).ifPresent(claim -> appraise(p, claim)))
                        .then(desk.offer((p, offer) -> appraise(p, offer.claim()))),
                desk.node("valorizacao", p -> support.claimHere(p).ifPresent(claim -> showGrowth(p, claim)))
                        .then(desk.offer((p, offer) -> showGrowth(p, offer.claim()))),
                desk.node("mercado", this::showMarket),
                desk.node("impostos", this::showTaxes).then(literal("pagar").executes(desk.run((p, c) -> payTaxes(p)))),
                desk.usage("remover", Permissions.ADMIN_ESTATE, "<número>").then(desk.offer(this::removeByAdmin)));
    }

    private LiteralArgumentBuilder<CommandSourceStack> text(String name, int maximum,
                                                            BiFunction<Listing, String, Listing> change) {
        return desk.usage(name, "<texto|limpar>").then(argument("texto", greedyString()).executes(desk.run((p, c) -> {
            String text = getString(c, "texto").strip();
            if (text.length() > maximum) {
                desk.send(p, "texto-longo", unparsed("maximo", String.valueOf(maximum)));
            } else {
                edit(p, listing -> change.apply(listing, CommandSupport.isClear(text) ? "" : text));
            }
        })));
    }

    // Quem vende

    private void announce(Player player, double price) {
        desk.claimToSell(player).filter(claim -> desk.isPrice(player, price)
                && desk.allowed(player, estate.listings().checkAnnounce(claim))).ifPresent(claim -> {
            boolean first = estate.listings().of(claim).isEmpty();
            support.whenDone(player, estate.listings().announce(claim, player.getUniqueId(), price), listing -> {
                desk.send(player, first ? "anunciou" : "mudou-preco", text.about(new Offer(claim, listing)));
                if (first) {
                    desk.send(player, "complete");
                }
            });
        });
    }

    private void edit(Player player, UnaryOperator<Listing> change) {
        desk.withOwnListing(player, (claim, listing) -> {
            // Quem já deu lances viu o anúncio como ele está.
            if (estate.auctions().of(claim).filter(auction -> auction.leader() != null).isPresent()) {
                desk.refuse(player, Problem.HAS_BIDS);
                return;
            }
            support.whenDone(player, estate.listings().edit(claim, player.getUniqueId(), change), saved ->
                    desk.send(player, "anuncio-mudou", text.about(new Offer(claim, saved))));
        });
    }

    private void setCategory(Player player, String category) {
        if (desk.settings().categories().containsKey(category)) {
            edit(player, listing -> listing.withCategory(category));
        } else {
            desk.send(player, "categoria-invalida", unparsed("categorias", support.words(desk.settings().categories().keySet())));
        }
    }

    private void setPlan(Player player, Plan plan) {
        EstateSettings.Financing rules = desk.settings().financing();
        if (!rules.enabled()) {
            desk.send(player, "parcelas.desligado");
        } else if (plan.down() < rules.minDown() || plan.down() > 99 || plan.installments() > rules.maxInstallments()
                || plan.interest() > rules.maxInterest()) {
            desk.send(player, "parcelas.condicoes-invalidas", unparsed("entrada", String.valueOf(rules.minDown())),
                    unparsed("parcelas", String.valueOf(rules.maxInstallments())),
                    unparsed("juros", String.valueOf(rules.maxInterest())));
        } else {
            edit(player, listing -> listing.withPlan(plan));
        }
    }

    private void addPoint(Player player) {
        desk.withOwnListing(player, (claim, listing) -> {
            int maximum = desk.settings().viewpoints();
            if (!claim.equals(context.claims().at(player.getLocation()))) {
                support.send(player, "terreno.fora");
            } else if (listing.points().size() >= maximum) {
                desk.send(player, "pontos-demais", unparsed("maximo", String.valueOf(maximum)));
            } else {
                edit(player, current -> current.withPoint(Place.of(player.getLocation())));
            }
        });
    }

    private void askToFeature(Player player) {
        EstateSettings.Featured rules = desk.settings().featured();
        desk.withOwnListing(player, (claim, listing) -> {
            if (payments.canPay(player, rules.price())) {
                desk.ask(player, () -> desk.withOffer(player, claim.id(), offer -> {
                    if (desk.sells(player, offer.claim()) && payments.canPay(player, rules.price())) {
                        support.whenDone(player, estate.listings().feature(offer.claim(), player.getUniqueId()), saved -> {
                            payments.sendReceipt(player, rules.price());
                            desk.send(player, "destacou", text.about(new Offer(claim, saved)),
                                    unparsed("data", CommandSupport.date(saved.featuredUntil())));
                        });
                    }
                }), "confirmar.destaque", text.about(new Offer(claim, listing)), unparsed("valor", text.money(rules.price())),
                        unparsed("tempo", Durations.text(rules.duration())));
            }
        });
    }

    /** Vender em nome do servidor: o dinheiro sai de circulação em vez de ir para o dono. */
    private void setOfficial(Player player, boolean official) {
        desk.withOwnListing(player, (claim, listing) -> {
            if (claim.isOwnedBy(player.getUniqueId())) {
                edit(player, current -> current.withOfficial(official));
            } else {
                support.send(player, "terreno.nao-e-seu");
            }
        });
    }

    private void withdraw(Player player) {
        desk.withOwnListing(player, (claim, listing) -> {
            Optional<Auction> auction = estate.auctions().of(claim);
            if (auction.isPresent()) {
                desk.refuse(player, Problem.IN_AUCTION);
                return;
            }
            support.whenDone(player, estate.listings().withdraw(claim, player.getUniqueId()), ignored ->
                    desk.send(player, "retirou", text.about(new Offer(claim, listing))));
        });
    }

    private void removeByAdmin(Player player, Offer offer) {
        Optional<Auction> auction = estate.auctions().of(offer.claim());
        support.whenDone(player, auction.isPresent() ? estate.auctions().cancel(auction.get(), player.getUniqueId())
                : estate.listings().withdraw(offer.claim(), player.getUniqueId()), ignored -> desk.send(player, "retirou", text.about(offer)));
    }

    /** Põe o terreno todo para alugar, em um subterreno que cobre a área inteira. */
    private void offerToRent(Player player, String conditions) {
        support.claimHere(player, ClaimRole.OWNER).ifPresent(claim -> {
            if (context.claims().isPledged(claim)) {
                desk.refuse(player, Problem.PLEDGED);
                return;
            }
            Subdivision.Box box = new Subdivision.Box(claim.area().minX(), Subdivision.Box.BOTTOM, claim.area().minZ(),
                    claim.area().maxX(), Subdivision.Box.TOP, claim.area().maxZ());
            Optional<Subdivision> whole = claim.subdivisions().stream().filter(s -> s.box().equals(box)).findFirst();
            if (whole.isPresent()) {
                offerToRent(player, claim, whole.get(), conditions);
            } else if (!claim.subdivisions().isEmpty() || subdivisions.check(claim, Language.current().wholeName()).isPresent()) {
                desk.send(player, "alugar-dividido");
            } else {
                support.whenDone(player, subdivisions.create(claim, Language.current().wholeName(), box, player.getUniqueId()), created ->
                        offerToRent(player, claim, created, conditions));
            }
        });
    }

    private void offerToRent(Player player, Claim claim, Subdivision place, String conditions) {
        support.runAt(player, new CommandSupport.Focus(claim.id(), place.id()), "terreno aluguel oferecer " + conditions);
    }

    // O catálogo

    private void overview(Player player) {
        UUID id = player.getUniqueId();
        desk.send(player, "resumo.titulo");
        desk.send(player, "resumo.mercado", unparsed("vendas", String.valueOf(estate.listings().search(Query.ALL).size())),
                unparsed("leiloes", String.valueOf(estate.listings().search(Query.ALL.inAuction()).size())),
                unparsed("alugueis", String.valueOf(rentals.available().size())));
        desk.send(player, "resumo.seu", unparsed("anuncios", String.valueOf(estate.listings().of(id).size())),
                unparsed("propostas", String.valueOf(estate.proposals().involving(id).size())),
                unparsed("parcelas", String.valueOf(estate.financings().involving(id).size())));
        desk.send(player, "resumo.comandos");
    }

    private Collection<String> options(String filter) {
        return switch (filter) {
            case "categoria" -> desk.settings().categories().keySet();
            case "ordem" -> Stream.of(Order.values()).map(Order::id).toList();
            case "tipo" -> List.of("venda", "leilao");
            case "parcelado" -> List.of(CommandSupport.YES);
            case "mundo" -> context.server().getWorlds().stream().map(World::getName).toList();
            case "preco" -> List.of("..10000", "10000..50000");
            case "tamanho" -> List.of("100..", "..1000");
            case "perto" -> List.of("500", "2000");
            default -> List.of();
        };
    }

    private void search(Player player, String typed) {
        Optional<Filters> filters = Filters.parse(typed, FILTERS);
        Optional<Query> query = filters.flatMap(f -> query(player, f));
        if (query.isEmpty()) {
            desk.send(player, "busca-invalida", unparsed("filtros", support.words(FILTERS)));
            return;
        }
        sendOffers(player, estate.listings().search(query.get()), filters.orElseThrow().page(), "catalogo.titulo",
                page -> EstateDesk.ROOT + "buscar " + filters.orElseThrow().atPage(page));
    }

    /** @return vazio se algum valor não faz sentido */
    private Optional<Query> query(Player player, Filters filters) {
        Optional<Range> price = range(filters.get("preco"));
        Optional<Range> blocks = range(filters.get("tamanho"));
        Optional<Order> order = filters.get("ordem").map(Order::byId).orElse(Optional.of(Order.NOVOS));
        Optional<String> near = filters.get("perto").filter(distance -> distance.matches("\\d{1,8}"));
        if (price.isEmpty() || blocks.isEmpty() || order.isEmpty() || filters.get("perto").isPresent() && near.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Query(filters.get("texto").orElse(""), filters.get("dono").orElse(""),
                filters.get("categoria").orElse("").toLowerCase(Locale.ROOT), filters.get("mundo").orElse(""), price.get(), blocks.get(),
                near.map(ignored -> player.getLocation()).orElse(null), near.map(Integer::parseInt).orElse(0),
                filters.get("tipo").filter("leilao"::equalsIgnoreCase).isPresent(),
                filters.get("parcelado").filter(CommandSupport.YES::equalsIgnoreCase).isPresent(), order.get()));
    }

    /** Lê "100..500", "100..", "..500" ou só "500", que é o máximo. */
    private static Optional<Range> range(Optional<String> typed) {
        if (typed.isEmpty()) {
            return Optional.of(Range.ANY);
        }
        Matcher matcher = RANGE.matcher(typed.get());
        if (!matcher.matches() || matcher.group(1) == null && matcher.group(3) == null) {
            return Optional.empty();
        }
        if (matcher.group(2) == null) {
            return Optional.of(new Range(0, Double.parseDouble(typed.get())));
        }
        return Optional.of(new Range(matcher.group(1) == null ? 0 : Double.parseDouble(matcher.group(1)),
                matcher.group(3) == null ? Double.MAX_VALUE : Double.parseDouble(matcher.group(3))));
    }

    private void sendOffers(Player player, List<Offer> offers, int page, String title,
                            IntFunction<String> command) {
        support.sendList(player, offers, page, "imobiliaria." + title, command, offer -> desk.send(player,
                estate.listings().isInAuction(offer.claim()) ? "catalogo.leilao" : "catalogo.linha", text.about(offer),
                component("destaque", offer.listing().isFeatured() ? support.text("imobiliaria.catalogo.destaque")
                        : Component.empty())));
    }

    private void show(Player player, Offer offer) {
        Claim claim = offer.claim();
        Listing listing = offer.listing();
        TagResolver about = text.about(offer);
        desk.send(player, "anuncio.titulo", about);
        if (!listing.description().isEmpty()) {
            desk.send(player, "anuncio.descricao", unparsed("descricao", listing.description()));
        }
        desk.send(player, "anuncio.lugar", about);
        Optional<Auction> auction = estate.auctions().of(claim);
        if (auction.isPresent()) {
            deals.showAuction(player, offer, auction.get());
            return;
        }
        desk.send(player, listing.negotiable() ? "anuncio.preco-negociavel" : "anuncio.preco", about,
                unparsed("avaliacao", text.money(estate.appraiser().appraise(claim).total())));
        plan(listing).ifPresent(plan -> desk.send(player, "anuncio.parcelas", text.plan(plan, listing.price())));
        desk.send(player, "anuncio.opcoes", about);
    }

    private Optional<Plan> plan(Listing listing) {
        return Optional.ofNullable(listing.plan()).filter(plan -> desk.settings().financing().enabled());
    }

    // Comprar

    private void askToBuy(Player player, Offer offer) {
        double price = offer.listing().price();
        if (desk.allowed(player, estate.sales().check(player.getUniqueId(), offer.claim())) && payments.canPay(player, price)) {
            desk.ask(player, () -> confirmed(player, offer, latest -> {
                if (payments.canPay(player, price)) {
                    support.whenDone(player, estate.sales().buy(player.getUniqueId(), latest.claim(), latest.listing()),
                            sale -> bought(player, sale));
                }
            }), "confirmar.compra", text.about(offer));
        }
    }

    private void askToFinance(Player player, Offer offer) {
        Optional<Plan> plan = plan(offer.listing());
        if (plan.isEmpty()) {
            desk.refuse(player, Problem.NO_PLAN);
            return;
        }
        double down = plan.get().downPayment(offer.listing().price());
        if (desk.allowed(player, estate.sales().check(player.getUniqueId(), offer.claim())) && payments.canPay(player, down)) {
            desk.ask(player, () -> confirmed(player, offer, latest -> {
                if (payments.canPay(player, down)) {
                    support.whenDone(player, estate.sales().finance(player.getUniqueId(), latest.claim(), latest.listing(), plan.get()),
                            sale -> {
                                bought(player, sale);
                                desk.send(player, "parcelas.comecou", text.plan(plan.get(), latest.listing().price()));
                            });
                }
            }), "confirmar.parcelado", text.about(offer), text.plan(plan.get(), offer.listing().price()),
                    unparsed("tolerancia", Durations.text(desk.settings().financing().tolerance())));
        }
    }

    /** Só segue se o que a pessoa leu antes de confirmar ainda vale. */
    private void confirmed(Player player, Offer read, Consumer<Offer> handler) {
        desk.withOffer(player, read.claim().id(), latest -> {
            Listing now = latest.listing();
            Listing before = read.listing();
            boolean same = now.price() == before.price() && Objects.equals(now.plan(), before.plan())
                    && now.seller().equals(before.seller()) && latest.claim().area().equals(read.claim().area());
            if (!same) {
                desk.refuse(player, Problem.CHANGED);
            } else if (desk.allowed(player, estate.sales().check(player.getUniqueId(), latest.claim()))) {
                handler.accept(latest);
            }
        });
    }

    private void bought(Player player, Sale sale) {
        desk.send(player, "comprou", unparsed("terreno", context.claims().byId(sale.claim()).map(Claim::name).orElse(sale.place())),
                unparsed("preco", text.money(sale.price())), unparsed("venda", String.valueOf(sale.id())));
    }

    private void toggleFavorite(Player player, Offer offer) {
        support.whenDone(player, estate.listings().toggleFavorite(player.getUniqueId(), offer.claim()), added ->
                desk.send(player, added ? "favoritos.guardou" : "favoritos.tirou", text.about(offer)));
    }

    // Histórico

    private void history(Player player, int page) {
        support.sendList(player, estate.sales().of(player.getUniqueId()), page, "imobiliaria.historico.titulo",
                target -> EstateDesk.ROOT + "historico " + target, sale -> desk.send(player,
                        "historico." + (sale.buyer().equals(player.getUniqueId()) ? "comprou" : "vendeu"), text.about(sale)));
    }

    /** Só quem fez parte da venda e a administração leem o contrato. */
    private void withSale(Player player, long id, Consumer<Sale> handler) {
        estate.sales().sale(id).filter(sale -> sale.involves(player.getUniqueId()) || player.hasPermission(Permissions.ADMIN_ESTATE))
                .ifPresentOrElse(handler, () -> desk.send(player, "contrato.inexistente", unparsed("venda", String.valueOf(id))));
    }

    private ContractBook contract() {
        return new ContractBook(support, desk);
    }

    private void giveBook(Player player, Sale sale) {
        if (player.getInventory().firstEmpty() < 0) {
            desk.send(player, "contrato.inventario-cheio");
            return;
        }
        player.getInventory().addItem(contract().item(sale));
        desk.send(player, "contrato.livro", unparsed("venda", String.valueOf(sale.id())));
    }

    private void appraise(Player player, Claim claim) {
        Appraiser.Appraisal appraisal = estate.appraiser().appraise(claim);
        desk.send(player, "avaliacao.titulo", unparsed("terreno", claim.name()), unparsed("total", text.money(appraisal.total())));
        desk.send(player, "avaliacao.partes", unparsed("tamanho", text.money(appraisal.land())),
                unparsed("lugar", text.money(appraisal.location())), unparsed("melhorias", text.money(appraisal.upgrades())),
                unparsed("blocos", String.valueOf(claim.area().blocks())));
        appraisal.nearby().ifPresent(perBlock -> desk.send(player, "avaliacao.vizinhos", unparsed("preco", text.money(perBlock))));
    }

    /** Por quanto o terreno já foi vendido, e quanto ele valorizou de uma venda para outra. */
    private void showGrowth(Player player, Claim claim) {
        List<Sale> history = estate.sales().history(claim.id());
        desk.send(player, history.isEmpty() ? "valorizacao.vazio" : "valorizacao.titulo", unparsed("terreno", claim.name()),
                unparsed("avaliacao", text.money(estate.appraiser().appraise(claim).total())));
        Sale previous = null;
        for (Sale sale : history) {
            desk.send(player, "valorizacao.linha", text.about(sale), unparsed("bloco", text.money(sale.pricePerBlock())),
                    component("variacao", previous == null ? Component.empty()
                            : change(previous.pricePerBlock(), sale.pricePerBlock())));
            previous = sale;
        }
    }

    /** A diferença entre dois valores, como "+12%". */
    private Component change(double before, double after) {
        long percent = before == 0 ? 0 : Math.round((after - before) / before * 100);
        return support.text("imobiliaria.valorizacao." + (percent > 0 ? "subiu" : percent < 0 ? "caiu" : "igual"),
                unparsed("porcento", String.valueOf(Math.abs(percent))));
    }

    private void showMarket(Player player) {
        Instant now = Instant.now();
        Duration period = Duration.ofDays(MARKET_DAYS);
        List<Sale> recent = estate.sales().between(now.minus(period), now);
        List<Sale> before = estate.sales().between(now.minus(period.multipliedBy(2)), now.minus(period));
        desk.send(player, "mercado.titulo", unparsed("dias", String.valueOf(MARKET_DAYS)));
        if (recent.isEmpty()) {
            desk.send(player, "mercado.vazio");
            return;
        }
        double average = perBlock(recent);
        desk.send(player, "mercado.vendas", unparsed("quantidade", String.valueOf(recent.size())),
                unparsed("total", text.money(recent.stream().mapToDouble(Sale::price).sum())));
        desk.send(player, "mercado.bloco", unparsed("preco", text.money(average)),
                component("variacao", before.isEmpty() ? Component.empty() : change(perBlock(before), average)));
    }

    private static double perBlock(List<Sale> sales) {
        return sales.stream().mapToDouble(Sale::price).sum() / sales.stream().mapToLong(sale -> sale.area().blocks()).sum();
    }

    // Impostos

    private void showTaxes(Player player) {
        UUID id = player.getUniqueId();
        double debt = estate.taxes().debt(id);
        EstateSettings.PropertyTax rules = desk.settings().propertyTax();
        if (!rules.isEnabled() && debt == 0) {
            desk.send(player, "imposto.desligado");
            return;
        }
        desk.send(player, "imposto.resumo", unparsed("preco", text.money(estate.taxes().amount(id))),
                unparsed("tempo", Durations.text(rules.interval())), unparsed("isento", String.valueOf(rules.exempt())));
        if (debt > 0) {
            desk.send(player, "imposto.divida", unparsed("divida", text.money(debt)));
        }
    }

    private void payTaxes(Player player) {
        double debt = estate.taxes().debt(player.getUniqueId());
        if (debt <= 0) {
            desk.send(player, "imposto.sem-divida");
        } else if (payments.canPay(player, debt)) {
            support.whenDone(player, estate.taxes().pay(player.getUniqueId()), ignored ->
                    desk.send(player, "imposto.pagou", unparsed("preco", text.money(debt))));
        }
    }
}
