package br.com.terralix.commands;

import static br.com.terralix.commands.EstateDesk.amount;
import static br.com.terralix.commands.EstateDesk.number;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.economy.Payments;
import br.com.terralix.realestate.Auction;
import br.com.terralix.realestate.AuctionService;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.Financing;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.realestate.ListingService.Query;
import br.com.terralix.realestate.Problem;
import br.com.terralix.realestate.Proposal;
import br.com.terralix.realestate.Proposal.Turn;
import br.com.terralix.utils.Durations;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** A parte da imobiliária em que dois lados se acertam: propostas, leilões e parcelas. */
final class EstateDeals {

    private static final int BIDS_SHOWN = 10;

    private final EstateDesk desk;
    private final EstateText text;
    private final CommandSupport support;
    private final Estate estate;
    private final Payments payments;

    EstateDeals(EstateDesk desk) {
        this.desk = desk;
        this.text = desk.text;
        this.support = desk.support;
        this.estate = desk.estate;
        this.payments = desk.payments;
    }

    List<LiteralArgumentBuilder<CommandSourceStack>> nodes() {
        return List.of(
                // Propostas
                desk.usage("proposta", "<número> <valor>").then(number("id").then(amount("valor").executes(desk.run((p, c) ->
                        desk.withOffer(p, getLong(c, "id"), offer -> propose(p, offer, amount(c, "valor"))))))),
                desk.node("propostas", this::listProposals),
                proposal("aceitar", this::askToAccept),
                proposal("recusar", this::refuse),
                desk.usage("contraproposta", "<proposta> <valor>").then(number("proposta").then(amount("valor").executes(desk.run((p, c) ->
                        withProposal(p, getLong(c, "proposta"), (claim, proposal, side) ->
                                counter(p, claim, proposal, side, amount(c, "valor"))))))),
                // Leilões
                desk.usage("leilao", "criar <lance inicial> <duração> [aumento] [preço mínimo] | cancelar")
                        .then(desk.usage("criar", "<lance inicial> <duração> [aumento] [preço mínimo]").then(amount("lance")
                                .then(CommandSupport.choice("duracao", List.of("1h", "12h", "1d", "3d", "7d"))
                                        .executes(desk.run((p, c) -> askToAuction(p, amount(c, "lance"), getString(c, "duracao"), 0, 0)))
                                        .then(amount("aumento").executes(desk.run((p, c) -> askToAuction(p, amount(c, "lance"),
                                                        getString(c, "duracao"), amount(c, "aumento"), 0)))
                                                .then(amount("minimo").executes(desk.run((p, c) -> askToAuction(p, amount(c, "lance"),
                                                        getString(c, "duracao"), amount(c, "aumento"), amount(c, "minimo")))))))))
                        .then(literal("cancelar").executes(desk.run((p, c) -> cancelAuction(p)))),
                desk.node("leiloes", this::listAuctions),
                desk.usage("lances", "<número>").then(desk.offer(this::showBids)),
                desk.usage("lance", "<número> <valor> [máximo]").then(number("id").then(amount("valor")
                        .executes(desk.run((p, c) -> desk.withOffer(p, getLong(c, "id"), offer ->
                                askToBid(p, offer, amount(c, "valor"), amount(c, "valor")))))
                        .then(amount("maximo").executes(desk.run((p, c) -> desk.withOffer(p, getLong(c, "id"), offer ->
                                askToBid(p, offer, amount(c, "valor"), amount(c, "maximo")))))))),
                // Parcelas
                desk.node("parcelas", this::listFinancings),
                desk.usage("pagar", "<número>").then(number("id").executes(desk.run((p, c) -> pay(p, getLong(c, "id"), false)))),
                desk.usage("quitar", "<número>").then(number("id").executes(desk.run((p, c) -> pay(p, getLong(c, "id"), true)))));
    }

    // Propostas

    @FunctionalInterface
    private interface ProposalHandler {

        void handle(Claim claim, Proposal proposal, Turn side);
    }

    @FunctionalInterface
    private interface ProposalAction {

        void handle(Player player, Claim claim, Proposal proposal, Turn side);
    }

    private LiteralArgumentBuilder<CommandSourceStack> proposal(String name, ProposalAction handler) {
        return desk.usage(name, "<proposta>").then(number("proposta").executes(desk.run((p, c) ->
                withProposal(p, getLong(c, "proposta"), (claim, proposal, side) -> handler.handle(p, claim, proposal, side)))));
    }

    /** Uma proposta de que a pessoa faz parte, por um dos lados. */
    private void withProposal(Player player, long id, ProposalHandler handler) {
        Optional<Proposal> found = estate.proposals().byId(id);
        Optional<Claim> claim = found.flatMap(proposal -> desk.context.claims().byId(proposal.claim()));
        Optional<Turn> side = found.flatMap(proposal -> estate.proposals().sideOf(player.getUniqueId(), proposal));
        if (claim.isPresent() && side.isPresent()) {
            handler.handle(claim.get(), found.orElseThrow(), side.get());
        } else {
            desk.refuse(player, Problem.NO_PROPOSAL);
        }
    }

    private void propose(Player player, Offer offer, double price) {
        if (desk.isPrice(player, price) && desk.allowed(player, estate.proposals().check(player.getUniqueId(), offer.claim()))
                && payments.canPay(player, price)) {
            support.whenDone(player, estate.proposals().propose(player.getUniqueId(), offer.claim(), price), proposal ->
                    desk.send(player, "proposta.enviou", text.about(offer), unparsed("valor", text.money(price)),
                            unparsed("tempo", Durations.text(desk.settings().proposalTime()))));
        }
    }

    private void listProposals(Player player) {
        List<Proposal> all = estate.proposals().involving(player.getUniqueId());
        desk.send(player, all.isEmpty() ? "proposta.vazio" : "proposta.titulo");
        for (Proposal proposal : all) {
            withProposal(player, proposal.id(), (claim, current, side) -> estate.listings().offer(claim.id()).ifPresent(offer ->
                    desk.send(player, "proposta." + (current.turn() == side ? "responder" : "esperando"), text.about(offer),
                            text.about(current), component("de", support.text("imobiliaria.proposta.de-"
                                    + (side == Turn.SELLER ? "comprador" : "voce"), text.about(current))))));
        }
    }

    /** Se é a vez de a pessoa responder. Quem espera pela resposta do outro só pode desistir. */
    private boolean isTurnOf(Player player, Proposal proposal, Turn side) {
        boolean turn = proposal.turn() == side;
        if (!turn) {
            desk.send(player, "proposta.espere");
        }
        return turn;
    }

    private void askToAccept(Player player, Claim claim, Proposal proposal, Turn side) {
        if (!isTurnOf(player, proposal, side) || !mayAccept(player, claim, proposal, side)) {
            return;
        }
        desk.withOffer(player, claim.id(), offer -> desk.ask(player, () -> withProposal(player, proposal.id(), (now, current, s) -> {
            if (current.price() != proposal.price() || current.turn() != proposal.turn()) {
                desk.refuse(player, Problem.CHANGED);
            } else if (mayAccept(player, now, current, s)) {
                support.whenDone(player, estate.proposals().accept(now, current), sale -> desk.send(player,
                        s == Turn.SELLER ? "proposta.vendeu" : "comprou", unparsed("terreno", sale.place()),
                        unparsed("jogador", support.name(sale.buyer())), unparsed("preco", text.money(sale.price())),
                        unparsed("venda", String.valueOf(sale.id()))));
            }
        }), side == Turn.SELLER ? "confirmar.aceitar" : "confirmar.aceitar-contraproposta", text.about(offer), text.about(proposal)));
    }

    private boolean mayAccept(Player player, Claim claim, Proposal proposal, Turn side) {
        Optional<Problem> problem = estate.proposals().checkAccept(claim, proposal);
        if (side == Turn.BUYER && problem.filter(p -> p == Problem.BUYER_WITHOUT_MONEY).isPresent()) {
            return payments.canPay(player, proposal.price());
        }
        problem.filter(p -> p == Problem.BUYER_WITHOUT_MONEY)
                .ifPresent(ignored -> estate.proposals().warnWithoutMoney(claim, proposal));
        return desk.allowed(player, problem);
    }

    private void counter(Player player, Claim claim, Proposal proposal, Turn side, double price) {
        if (isTurnOf(player, proposal, side) && desk.isPrice(player, price)
                && (side == Turn.SELLER || payments.canPay(player, price))) {
            support.whenDone(player, estate.proposals().counter(claim, proposal, price), saved ->
                    desk.send(player, "proposta.respondeu", text.about(saved)));
        }
    }

    private void refuse(Player player, Claim claim, Proposal proposal, Turn side) {
        support.whenDone(player, estate.proposals().refuse(claim, proposal, side), ignored ->
                desk.send(player, side == Turn.SELLER ? "proposta.recusou" : "proposta.desistiu", text.about(proposal)));
    }

    // Leilões

    private void askToAuction(Player player, double start, String typed, double wantedIncrement, double reserve) {
        EstateSettings.Auctions rules = desk.settings().auctions();
        Optional<Duration> duration = Durations.parse(typed).filter(time -> time.compareTo(rules.minimum()) >= 0
                && time.compareTo(rules.maximum()) <= 0);
        if (duration.isEmpty()) {
            desk.send(player, "leilao.duracao-invalida", unparsed("minimo", Durations.text(rules.minimum())),
                    unparsed("maximo", Durations.text(rules.maximum())));
            return;
        }
        double smallest = estate.auctions().minimumIncrement(start);
        double increment = wantedIncrement == 0 ? smallest : wantedIncrement;
        if (increment < smallest) {
            desk.send(player, "leilao.aumento-invalido", unparsed("minimo", text.money(smallest)));
            return;
        }
        desk.claimToSell(player).filter(claim -> mayAuction(player, claim, start, reserve)).ifPresent(claim ->
                desk.ask(player, () -> desk.context.claims().byId(claim.id()).filter(now -> desk.sells(player, now)
                        && mayAuction(player, now, start, reserve)).ifPresent(now -> support.whenDone(player, estate.auctions().open(now,
                        player.getUniqueId(), start, increment, reserve, duration.get()), auction -> desk.send(player, "leilao.criou",
                        unparsed("terreno", now.name()), unparsed("data", CommandSupport.date(auction.endsAt()))))),
                        "confirmar.leilao", unparsed("terreno", claim.name()), unparsed("inicial", text.money(start)),
                        unparsed("aumento", text.money(increment)), unparsed("tempo", Durations.text(duration.get())),
                        unparsed("minimo", reserve == 0 ? "-" : text.money(reserve))));
    }

    private boolean mayAuction(Player player, Claim claim, double start, double reserve) {
        return desk.isPrice(player, start) && (reserve == 0 || desk.isPrice(player, reserve)) && desk.allowed(player,
                estate.listings().checkAnnounce(claim));
    }

    private void cancelAuction(Player player) {
        desk.claimToSell(player).ifPresent(claim -> estate.auctions().of(claim).ifPresentOrElse(auction -> {
            if (auction.leader() != null) {
                desk.refuse(player, Problem.HAS_BIDS);
                return;
            }
            support.whenDone(player, estate.auctions().cancel(auction, player.getUniqueId()), ignored ->
                    desk.send(player, "leilao.cancelou", unparsed("terreno", claim.name())));
        }, () -> desk.refuse(player, Problem.NO_AUCTION)));
    }

    private void listAuctions(Player player) {
        List<Offer> offers = estate.listings().search(Query.ALL.inAuction());
        desk.send(player, offers.isEmpty() ? "leilao.vazio" : "leilao.titulo");
        offers.forEach(offer -> estate.auctions().of(offer.claim()).ifPresent(auction ->
                desk.send(player, "leilao.linha", text.about(offer), text.about(player, auction))));
    }

    void showAuction(Player player, Offer offer, Auction auction) {
        TagResolver about = TagResolver.resolver(text.about(offer), text.about(player, auction));
        desk.send(player, "leilao.situacao", about);
        if (auction.isLedBy(player.getUniqueId())) {
            desk.send(player, "leilao.voce-lidera", about);
        }
        desk.send(player, "leilao.opcoes", about);
    }

    private void showBids(Player player, Offer offer) {
        Optional<Auction> auction = estate.auctions().of(offer.claim());
        if (auction.isEmpty()) {
            desk.refuse(player, Problem.NO_AUCTION);
            return;
        }
        support.whenDone(player, estate.auctions().bids(auction.get(), BIDS_SHOWN), bids -> {
            desk.send(player, bids.isEmpty() ? "leilao.sem-lances" : "leilao.lances", text.about(offer));
            bids.forEach(bid -> desk.send(player, "leilao.linha-lance", unparsed("jogador", support.name(bid.player())),
                    unparsed("valor", text.money(bid.amount())), unparsed("data", CommandSupport.date(bid.at()))));
        });
    }

    private void askToBid(Player player, Offer offer, double value, double maximum) {
        Optional<Auction> auction = estate.auctions().of(offer.claim());
        if (auction.isEmpty()) {
            desk.refuse(player, Problem.NO_AUCTION);
        } else if (mayBid(player, offer.claim(), auction.get(), value, maximum)) {
            desk.ask(player, () -> desk.withOffer(player, offer.claim().id(), now -> estate.auctions().of(now.claim())
                            .filter(current -> current.id() == auction.get().id()).ifPresentOrElse(current -> {
                                if (mayBid(player, now.claim(), current, value, maximum)) {
                                    bid(player, now, current, value, maximum);
                                }
                            }, () -> desk.refuse(player, Problem.NO_AUCTION))), "confirmar.lance", text.about(offer),
                    unparsed("valor", text.money(value)), unparsed("maximo", text.money(maximum)));
        }
    }

    private boolean mayBid(Player player, Claim claim, Auction auction, double value, double maximum) {
        Optional<Problem> problem = estate.auctions().checkBid(claim, auction, player.getUniqueId(), value, maximum);
        if (problem.filter(p -> p == Problem.LOW_BID).isPresent()) {
            desk.send(player, auction.isLedBy(player.getUniqueId()) ? "leilao.aumente-o-maximo" : "leilao.lance-baixo",
                    text.about(player, auction));
            return false;
        }
        return desk.allowed(player, problem) && desk.isPrice(player, maximum)
                && payments.canPay(player, AuctionService.cost(auction, player.getUniqueId(), maximum));
    }

    private void bid(Player player, Offer offer, Auction auction, double value, double maximum) {
        boolean leading = auction.isLedBy(player.getUniqueId());
        support.whenDone(player, estate.auctions().bid(offer.claim(), auction, player.getUniqueId(), value, maximum), now ->
                desk.send(player, leading ? "leilao.aumentou" : now.isLedBy(player.getUniqueId()) ? "leilao.deu-lance"
                        : "leilao.coberto", text.about(offer), text.about(player, now)));
    }

    // Parcelas

    private void listFinancings(Player player) {
        List<Financing> all = estate.financings().involving(player.getUniqueId());
        desk.send(player, all.isEmpty() ? "parcelas.vazio" : "parcelas.titulo");
        for (Financing financing : all) {
            desk.context.claims().byId(financing.claim()).ifPresent(claim -> desk.send(player, "parcelas."
                    + (!financing.buyer().equals(player.getUniqueId()) ? "a-receber" : financing.isLate() ? "atrasada" : "a-pagar"),
                    text.about(claim, financing)));
        }
    }

    private void pay(Player player, long id, boolean everything) {
        Optional<Claim> claim = desk.context.claims().byId(id);
        Optional<Financing> financing = claim.flatMap(estate.financings()::of)
                .filter(found -> found.buyer().equals(player.getUniqueId()));
        if (financing.isEmpty()) {
            desk.send(player, "parcelas.nenhuma");
            return;
        }
        int count = everything ? financing.get().remaining() : 1;
        double total = everything ? financing.get().debt() : financing.get().installment();
        if (payments.canPay(player, total)) {
            // Quitar termina com um aviso próprio, que também vai para quem vendeu.
            support.whenDone(player, estate.financings().pay(claim.orElseThrow(), financing.get(), count), paid -> {
                payments.sendReceipt(player, total);
                if (paid.remaining() > 0) {
                    desk.send(player, "parcelas.pagou", text.about(claim.get(), paid));
                }
            });
        }
    }
}
