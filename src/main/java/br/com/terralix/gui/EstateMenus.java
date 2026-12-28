package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.commands.CommandSupport.Focus;
import br.com.terralix.commands.EstateText;
import br.com.terralix.commands.Permissions;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.realestate.Auction;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.Financing;
import br.com.terralix.realestate.Listing;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.realestate.ListingService.Order;
import br.com.terralix.realestate.ListingService.Query;
import br.com.terralix.realestate.Plan;
import br.com.terralix.realestate.Proposal;
import br.com.terralix.realestate.Proposal.Turn;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** Os menus da imobiliária. O que muda alguma coisa executa o comando equivalente. */
final class EstateMenus {

    private static final String CMD = "terreno imobiliaria ";
    private static final String CONFIRM = CMD + "confirmar";

    private final MenuData data;
    private final Estate estate;
    private final EstateText text;
    private final RentalMenus rentals;

    EstateMenus(MenuData data, RentalMenus rentals) {
        this.data = data;
        this.estate = data.estate();
        this.text = data.estateText();
        this.rentals = rentals;
    }

    static boolean isOpenTo(MenuData data, Player player) {
        return player.hasPermission(Permissions.ESTATE) && data.context().isActive(Estate.MODULE);
    }

    Screen main(ClaimMenus claims) {
        return new Screen("imobiliaria", canvas -> {
            UUID id = canvas.viewerId();
            canvas.button("a-venda", click -> click.open(catalog(Query.ALL)), count(estate.listings().search(Query.ALL).size()));
            canvas.button("leiloes", click -> click.open(catalog(Query.ALL.inAuction())),
                    count(estate.listings().search(Query.ALL.inAuction()).size()));
            if (canvas.viewer().hasPermission(Permissions.RENTAL) && data.context().isActive(RentalService.MODULE)) {
                canvas.button("para-alugar", click -> click.open(rentals.available()), count(data.rentals().available().size()));
            }
            canvas.button("anunciar", click -> claims.choose(click, ClaimRole.OWNER, this::manage));
            canvas.button("meus-anuncios", click -> click.open(offers("meus-anuncios", viewer -> estate.listings().of(viewer))),
                    count(estate.listings().of(id).size()));
            List<Proposal> proposals = estate.proposals().involving(id);
            canvas.button("propostas", Look.glowing(proposals.stream().anyMatch(proposal -> isTurnOf(id, proposal))),
                    click -> click.open(proposals()), count(proposals.size()));
            canvas.button("negocios", click -> click.open(history()), count(estate.sales().of(id).size()));
            List<Financing> financings = estate.financings().involving(id);
            canvas.button("parcelas", Look.glowing(financings.stream().anyMatch(Financing::isLate)),
                    click -> click.open(financings()), count(financings.size()));
            canvas.button("favoritos", click -> click.open(offers("imoveis-favoritos",
                    viewer -> estate.listings().favorites(viewer))), count(estate.listings().favorites(id).size()));
            canvas.button("mercado", click -> click.runAndClose(null, CMD + "mercado"));
            double debt = estate.taxes().debt(id);
            if (estate.taxes().isEnabled() || debt > 0) {
                canvas.button("impostos", Look.glowing(debt > 0), click -> click.confirm("confirmar-imposto",
                        c -> c.run(CMD + "impostos pagar"), unparsed("divida", text.money(debt))),
                        unparsed("preco", text.money(estate.taxes().amount(id))), unparsed("divida", text.money(debt)));
            }
            if (estate.visits().isTouring(canvas.viewer())) {
                canvas.button("voltar-visita", click -> click.runAndClose(null, CMD + "voltar"));
            }
        });
    }

    private static TagResolver count(int amount) {
        return unparsed("quantidade", String.valueOf(amount));
    }

    // O catálogo

    private Screen catalog(Query query) {
        return new Screen("imoveis", canvas -> {
            canvas.button("ordem", click -> {
                Order next = MenuData.next(Order.values(), query.order());
                click.replace(catalog(query.withOrder(next == null ? Order.values()[0] : next)));
            }, component("ordem", canvas.word("ordem-imovel-" + query.order().id())));
            canvas.button("categoria", click -> click.replace(catalog(query.withCategory(nextCategory(query.category())))),
                    component("categoria", query.category().isEmpty() ? canvas.word("todos")
                            : canvas.word("categoria-imovel", unparsed("categoria", categoryName(query.category())))));
            canvas.button("procurar", click -> {
                if (click.isRight()) {
                    click.replace(catalog(query.withText("")));
                } else {
                    click.ask("perguntar-procura", typed -> click.replace(catalog(query.withText(typed))));
                }
            }, unparsed("procura", query.text().isEmpty() ? "-" : query.text()));
            canvas.button("busca-avancada", click -> click.ask("perguntar-busca",
                    typed -> click.runAndClose(null, CMD + "buscar " + typed)));
            canvas.list(estate.listings().search(query), offer -> entry(canvas, offer));
        });
    }

    /** A categoria seguinte, passando por "todas". */
    private String nextCategory(String category) {
        List<String> all = new ArrayList<>(categories());
        all.addFirst("");
        return all.get((all.indexOf(category) + 1) % all.size());
    }

    private List<String> categories() {
        return List.copyOf(data.settings().estate().categories().keySet());
    }

    private String categoryName(String category) {
        return estate.listings().categoryName(category);
    }

    private Screen offers(String id, Function<UUID, List<Offer>> offers) {
        return new Screen(id, canvas -> canvas.list(offers.apply(canvas.viewerId()), offer -> entry(canvas, offer)));
    }

    private Entry entry(Canvas canvas, Offer offer) {
        Claim claim = offer.claim();
        Optional<Auction> auction = estate.auctions().of(claim);
        TagResolver about = auction.map(found -> TagResolver.resolver(text.about(offer), text.about(canvas.viewer(), found)))
                .orElseGet(() -> text.about(offer));
        return new Entry(auction.isPresent() ? "leilao" : "imovel",
                Look.glowing(offer.listing().isFeatured()).withText(offer.listing().description()), click -> {
                    if (click.isRight()) {
                        visit(click, claim);
                    } else if (click.isShift()) {
                        click.run(CMD + "favoritar " + claim.id());
                    } else {
                        click.open(detail(claim.id()));
                    }
                }, about, component("favorito", canvas.word(isFavorite(canvas, claim) ? "sim" : "nao")));
    }

    private boolean isFavorite(Canvas canvas, Claim claim) {
        return estate.listings().isFavorite(canvas.viewerId(), claim);
    }

    private static void visit(Click click, Claim claim) {
        click.runAndClose(null, CMD + "visitar " + claim.id());
    }

    /** Um anúncio, para quem pode comprar. */
    private Screen detail(long id) {
        return new Screen("imovel", () -> estate.listings().offer(id).map(text::about).orElse(TagResolver.empty()), canvas -> {
            Offer offer = estate.listings().offer(id).orElse(null);
            if (offer == null) {
                canvas.gone();
                return;
            }
            Claim claim = offer.claim();
            Listing listing = offer.listing();
            Player viewer = canvas.viewer();
            TagResolver about = text.about(offer);
            canvas.label("terreno", Look.text(listing.description()), about);
            canvas.label("estimativa", unparsed("avaliacao", text.money(estate.appraiser().appraise(claim).total())),
                    count(estate.sales().history(id).size()));
            canvas.button("visitar", click -> visit(click, claim), count(listing.points().size()));
            canvas.button("favoritar", Look.glowing(isFavorite(canvas, claim)), click -> click.run(CMD + "favoritar " + id));
            canvas.button("valorizacao", click -> click.runAndClose(null, CMD + "valorizacao " + id));
            Optional<Auction> auction = estate.auctions().of(claim);
            if (auction.isPresent()) {
                auctionButtons(canvas, claim, auction.get(), about);
            } else if (!claim.isOwnedBy(viewer.getUniqueId())) {
                saleButtons(canvas, offer, about);
            }
            if (claim.isOwnedBy(viewer.getUniqueId())) {
                canvas.button("cuidar", click -> click.open(manage(id)));
            }
            if (viewer.hasPermission(Permissions.ADMIN_ESTATE)) {
                canvas.button("remover", click -> click.confirm("confirmar-tirar-anuncio", c -> c.run(CMD + "remover " + id), about));
            }
        });
    }

    private void saleButtons(Canvas canvas, Offer offer, TagResolver about) {
        long id = offer.claim().id();
        Listing listing = offer.listing();
        canvas.button("comprar", click -> click.confirmCommand("confirmar-imovel", null, CMD + "comprar " + id, CONFIRM, about), about);
        Plan plan = listing.plan();
        if (plan != null && data.settings().estate().financing().enabled()) {
            TagResolver terms = text.plan(plan, listing.price());
            canvas.button("parcelado", click -> click.confirmCommand("confirmar-parcelado", null,
                    CMD + "comprar " + id + " parcelado", CONFIRM, about, terms), terms);
        }
        if (listing.negotiable()) {
            canvas.button("proposta", click -> click.ask("perguntar-proposta",
                    value -> click.run(CMD + "proposta " + id + " " + value), about), about);
        }
    }

    private void auctionButtons(Canvas canvas, Claim claim, Auction auction, TagResolver about) {
        TagResolver bids = TagResolver.resolver(about, text.about(canvas.viewer(), auction));
        canvas.label("leilao", Look.glowing(auction.isLedBy(canvas.viewerId())), bids);
        canvas.button("lances", click -> click.runAndClose(null, CMD + "lances " + claim.id()));
        if (!claim.isOwnedBy(canvas.viewerId())) {
            canvas.button("lance", click -> click.ask("perguntar-lance", maximum -> {
                // Quem já está na frente só aumenta o máximo; os outros começam pelo menor lance que vale.
                double smallest = estate.auctions().of(claim).map(Auction::minimumBid).orElse(auction.minimumBid());
                click.confirmCommand("confirmar-lance", null, CMD + "lance " + claim.id() + " "
                        + BigDecimal.valueOf(smallest).toPlainString() + " " + maximum, CONFIRM, bids, unparsed("maximo", maximum));
            }, bids), bids);
        }
    }

    // Quem vende

    /** O anúncio de um terreno, para o dono. */
    Screen manage(long id) {
        Focus place = new Focus(id, null);
        return new Screen("anuncio", () -> data.claim(id).map(data::about).orElse(TagResolver.empty()), canvas -> {
            Claim claim = data.claim(id).orElse(null);
            UUID viewer = canvas.viewerId();
            if (claim == null || !claim.isOwnedBy(viewer)) {
                canvas.gone();
                return;
            }
            Listing listing = estate.listings().of(claim).orElse(null);
            Optional<Auction> auction = estate.auctions().of(claim);
            canvas.label("estimativa", unparsed("avaliacao", text.money(estate.appraiser().appraise(claim).total())),
                    unparsed("blocos", String.valueOf(claim.area().blocks())));
            if (auction.isPresent()) {
                TagResolver about = text.about(canvas.viewer(), auction.get());
                canvas.label("leilao", about);
                if (auction.get().leader() == null) {
                    canvas.button("cancelar-leilao", click -> click.run(place, CMD + "leilao cancelar"));
                }
            } else {
                canvas.button("preco", click -> click.ask("perguntar-preco", value -> click.run(place, CMD + "vender " + value)),
                        unparsed("preco", listing == null ? "-" : text.money(listing.price())));
                canvas.button("leiloar", click -> click.ask("perguntar-leilao", typed -> click.confirmCommand("confirmar-leilao",
                        place, CMD + "leilao criar " + typed, CONFIRM, data.about(claim), unparsed("condicoes", typed))));
                if (listing == null && data.context().isActive(RentalService.MODULE)) {
                    canvas.button("alugar", click -> click.ask("perguntar-aluguel",
                            typed -> click.run(place, CMD + "alugar " + typed)));
                }
            }
            if (listing != null) {
                listingButtons(canvas, place, listing, auction.isPresent());
            }
        });
    }

    private void listingButtons(Canvas canvas, Focus place, Listing listing, boolean auction) {
        canvas.button("titulo", click -> edit(click, place, "titulo", "perguntar-titulo"),
                unparsed("titulo", listing.title().isEmpty() ? "-" : listing.title()));
        canvas.button("descricao", Look.text(listing.description()), click -> edit(click, place, "descricao", "perguntar-descricao"));
        canvas.button("categoria", click -> {
            List<String> all = categories();
            click.run(place, CMD + "categoria " + all.get((all.indexOf(listing.category()) + 1) % all.size()));
        }, unparsed("categoria", categoryName(listing.category())));
        canvas.button("ponto", click -> click.runAndClose(null, CMD + "ponto" + (click.isRight() ? " limpar" : "")),
                count(listing.points().size()), unparsed("maximo", String.valueOf(data.settings().estate().viewpoints())));
        canvas.button("destacar", Look.glowing(listing.isFeatured()), click -> click.confirmCommand("confirmar-destaque", place,
                CMD + "destacar", CONFIRM, unparsed("preco", text.money(data.settings().estate().featured().price()))),
                unparsed("preco", text.money(data.settings().estate().featured().price())),
                component("destaque", canvas.word(listing.isFeatured() ? "sim" : "nao")));
        if (auction) {
            return;
        }
        canvas.button("negociar", Look.glowing(listing.negotiable()),
                click -> click.run(place, CMD + "negociar " + (listing.negotiable() ? "nao" : "sim")),
                component("negociar", canvas.word(listing.negotiable() ? "sim" : "nao")));
        if (data.settings().estate().financing().enabled()) {
            Plan plan = listing.plan();
            canvas.button("parcelar", Look.glowing(plan != null), click -> {
                if (click.isRight()) {
                    click.run(place, CMD + "parcelar nao");
                } else {
                    click.ask("perguntar-parcelas", typed -> click.run(place, CMD + "parcelar " + typed));
                }
            }, component("parcelas", plan == null ? canvas.word("nao")
                    : canvas.word("condicoes-parcelas", text.plan(plan, listing.price()))));
        }
        canvas.button("retirar", click -> click.run(place, CMD + "retirar"));
    }

    private static void edit(Click click, Focus place, String field, String question) {
        if (click.isRight()) {
            click.run(place, CMD + field + " limpar");
        } else {
            click.ask(question, typed -> click.run(place, CMD + field + " " + typed));
        }
    }

    // Propostas

    private boolean isTurnOf(UUID player, Proposal proposal) {
        return estate.proposals().sideOf(player, proposal).filter(side -> side == proposal.turn()).isPresent();
    }

    private Screen proposals() {
        return new Screen("propostas", canvas -> canvas.list(estate.proposals().involving(canvas.viewerId()), proposal -> {
            TagResolver offer = estate.listings().offer(proposal.claim()).map(text::about).orElse(TagResolver.empty());
            boolean turn = isTurnOf(canvas.viewerId(), proposal);
            boolean buying = estate.proposals().sideOf(canvas.viewerId(), proposal).orElse(Turn.SELLER) == Turn.BUYER;
            TagResolver about = TagResolver.resolver(offer, text.about(proposal));
            return new Entry(turn ? "responder" : "esperando", Look.head(proposal.buyer()), click -> {
                if (click.isRight()) {
                    click.confirm("confirmar-recusa", c -> c.run(CMD + "recusar " + proposal.id()), about);
                } else if (turn && click.isShift()) {
                    click.ask("perguntar-proposta", value -> click.run(CMD + "contraproposta " + proposal.id() + " " + value), about);
                } else if (turn) {
                    click.confirmCommand(buying ? "confirmar-comprar-proposta" : "confirmar-vender-proposta", null,
                            CMD + "aceitar " + proposal.id(), CONFIRM, about);
                } else {
                    click.open(detail(proposal.claim()));
                }
            }, about);
        }));
    }

    // Negócios fechados e parcelas

    private Screen history() {
        return new Screen("negocios", canvas -> canvas.list(estate.sales().of(canvas.viewerId()), sale -> {
            UUID viewer = canvas.viewerId();
            return new Entry(sale.buyer().equals(viewer) ? "comprou" : "vendeu", Look.PLAIN, click -> {
                if (click.isRight()) {
                    click.run(CMD + "contrato " + sale.id() + " livro");
                } else {
                    click.runAndClose(null, CMD + "contrato " + sale.id());
                }
            }, text.about(sale));
        }));
    }

    private Screen financings() {
        return new Screen("parcelas", canvas -> canvas.list(estate.financings().involving(canvas.viewerId()), financing -> {
            boolean paying = financing.buyer().equals(canvas.viewerId());
            TagResolver about = data.claim(financing.claim()).map(claim -> text.about(claim, financing)).orElse(TagResolver.empty());
            return new Entry(!paying ? "a-receber" : financing.isLate() ? "atrasada" : "a-pagar", Look.PLAIN, click -> {
                if (paying && click.isRight()) {
                    click.confirm("confirmar-quitar", c -> c.run(CMD + "quitar " + financing.claim()), about);
                } else if (paying) {
                    click.confirm("confirmar-parcela", c -> c.run(CMD + "pagar " + financing.claim()), about);
                }
            }, about);
        }));
    }
}
