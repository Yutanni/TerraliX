package br.com.terralix.commands;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.realestate.Auction;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.Financing;
import br.com.terralix.realestate.Listing;
import br.com.terralix.realestate.ListingService;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.realestate.Plan;
import br.com.terralix.realestate.Proposal;
import br.com.terralix.realestate.Sale;
import br.com.terralix.utils.Durations;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

/** O que os comandos e os menus mostram sobre cada coisa da imobiliária. */
public final class EstateText {

    private final CommandSupport support;
    private final Context context;
    private final Estate estate;
    private final Payments payments;

    public EstateText(CommandSupport support, Context context, Estate estate, Payments payments) {
        this.support = support;
        this.context = context;
        this.estate = estate;
        this.payments = payments;
    }

    /** O que qualquer mensagem sobre um anúncio pode mostrar. */
    public TagResolver about(Offer offer) {
        Claim claim = offer.claim();
        Listing listing = offer.listing();
        return TagResolver.resolver(unparsed("id", String.valueOf(claim.id())),
                unparsed("titulo", ListingService.title(claim, listing)), unparsed("terreno", claim.name()),
                unparsed("dono", sellerName(offer)), unparsed("preco", money(estate.listings().price(offer))),
                unparsed("largura", String.valueOf(claim.area().width())),
                unparsed("comprimento", String.valueOf(claim.area().length())),
                unparsed("blocos", String.valueOf(claim.area().blocks())), unparsed("onde", support.where(claim)),
                unparsed("nivel", context.settings().get().level(claim.level()).name()),
                unparsed("categoria", estate.listings().categoryName(listing.category())));
    }

    private String sellerName(Offer offer) {
        return offer.listing().official() ? serverName() : support.name(offer.claim().owner());
    }

    String serverName() {
        return PlainTextComponentSerializer.plainText()
                .serialize(support.text("imobiliaria.servidor"));
    }

    public TagResolver plan(Plan plan, double price) {
        return TagResolver.resolver(unparsed("entrada", money(plan.downPayment(price))),
                unparsed("quantidade", String.valueOf(plan.installments())),
                unparsed("parcela", money(plan.installment(price))), unparsed("dias", String.valueOf(plan.days())),
                unparsed("total", money(plan.total(price))));
    }

    public TagResolver about(Sale sale) {
        return TagResolver.resolver(unparsed("venda", String.valueOf(sale.id())), unparsed("terreno", sale.place()),
                unparsed("vendedor", sale.official() ? serverName() : support.name(sale.seller())),
                unparsed("comprador", support.name(sale.buyer())), unparsed("preco", money(sale.price())),
                unparsed("data", CommandSupport.date(sale.soldAt())),
                component("tipo", support.text("imobiliaria.tipo." + sale.kind().id())));
    }

    public TagResolver about(Proposal proposal) {
        return TagResolver.resolver(unparsed("proposta", String.valueOf(proposal.id())),
                unparsed("jogador", support.name(proposal.buyer())), unparsed("valor", money(proposal.price())),
                unparsed("tempo", Durations.text(Duration.between(Instant.now(), proposal.expiresAt()))));
    }

    public TagResolver about(Player viewer, Auction auction) {
        UUID leader = auction.leader();
        return TagResolver.resolver(unparsed("lance", auction.leader() == null ? "-" : money(auction.price())),
                unparsed("proximo", money(auction.minimumBid())), unparsed("aumento", money(auction.increment())),
                unparsed("lider", leader == null ? "-" : support.name(leader)),
                unparsed("tempo", Durations.text(Duration.between(Instant.now(), auction.endsAt()))),
                component("reserva", support.text("imobiliaria.leilao." + (auction.reserve() == 0 ? "sem-reserva"
                        : auction.reachesReserve() ? "reserva-atingida" : "reserva-nao-atingida"))),
                unparsed("seu-maximo", auction.isLedBy(viewer.getUniqueId()) ? money(auction.held()) : "-"));
    }

    public TagResolver about(Claim claim, Financing financing) {
        return TagResolver.resolver(unparsed("id", String.valueOf(claim.id())), unparsed("terreno", claim.name()),
                unparsed("jogador", support.name(financing.buyer())), unparsed("parcela", money(financing.installment())),
                unparsed("pagas", String.valueOf(financing.paid())), unparsed("quantidade", String.valueOf(financing.installments())),
                unparsed("falta", money(financing.debt())), unparsed("data", CommandSupport.date(financing.dueAt())),
                unparsed("tempo", Durations.text(estate.financings().timeLeft(financing))));
    }

    public String money(double amount) {
        return payments.format(amount);
    }
}
