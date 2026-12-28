package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.realestate.Proposal.Turn;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Durations;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * Propostas e contrapropostas. O dinheiro só sai de quem compra quando a venda acontece. Usado na thread
 * principal.
 */
public final class ProposalService {

    private final Context context;
    private final Market market;
    private final SaleService sales;
    private final Payments payments;
    private final MailService mail;

    ProposalService(Context context, Market market, SaleService sales, Payments payments, MailService mail) {
        this.context = context;
        this.market = market;
        this.sales = sales;
        this.payments = payments;
        this.mail = mail;
    }

    public Optional<Proposal> byId(long id) {
        return Optional.ofNullable(market.proposals.get(id));
    }

    /** As propostas de um terreno, da maior para a menor. */
    public List<Proposal> of(Claim claim) {
        return market.proposals(claim.id());
    }

    /** As que o jogador fez e as que ele pode responder como dono. */
    public List<Proposal> involving(UUID player) {
        return market.proposals.values().stream().filter(proposal -> proposal.buyer().equals(player) || sells(player, proposal))
                .sorted(Comparator.comparingLong(Proposal::id)).toList();
    }

    /** De que lado da negociação o jogador está, se ele faz parte dela. */
    public Optional<Turn> sideOf(UUID player, Proposal proposal) {
        return proposal.buyer().equals(player) ? Optional.of(Turn.BUYER)
                : sells(player, proposal) ? Optional.of(Turn.SELLER) : Optional.empty();
    }

    private boolean sells(UUID player, Proposal proposal) {
        return context.claims().byId(proposal.claim()).filter(claim -> claim.isOwnedBy(player)).isPresent();
    }

    // Quem compra

    public Optional<Problem> check(UUID buyer, Claim claim) {
        Optional<Problem> problem = sales.check(buyer, claim);
        if (problem.isPresent()) {
            return problem;
        }
        if (!market.listing(claim.id()).orElseThrow().negotiable()) {
            return Optional.of(Problem.NOT_NEGOTIABLE);
        }
        List<Proposal> own = market.proposals.values().stream().filter(proposal -> proposal.buyer().equals(buyer)).toList();
        if (own.stream().anyMatch(proposal -> proposal.claim() == claim.id())) {
            return Optional.of(Problem.ALREADY_PROPOSED);
        }
        return own.size() >= market.settings().proposalsPerPlayer() ? Optional.of(Problem.TOO_MANY_PROPOSALS) : Optional.empty();
    }

    public CompletableFuture<Proposal> propose(UUID buyer, Claim claim, double price) {
        Proposal draft = new Proposal(0, claim.id(), buyer, price, claim.area().blocks(), Turn.SELLER, expiry());
        return market.change(claim, connection -> EstateRepository.insert(connection, draft)).thenApply(proposal -> {
            market.proposals.put(proposal.id(), proposal);
            mail.notify(claim.owner(), "imobiliaria.aviso.proposta", about(claim, proposal));
            return proposal;
        });
    }

    // Os dois lados

    /** Aceitar vende o terreno na hora pelo valor da proposta. */
    public Optional<Problem> checkAccept(Claim claim, Proposal proposal) {
        Optional<Problem> problem = sales.check(proposal.buyer(), claim);
        if (problem.isPresent()) {
            return problem;
        }
        if (proposal.blocks() != claim.area().blocks()) {
            return Optional.of(Problem.CHANGED);
        }
        return context.economy().isAvailable() && context.economy().has(proposal.buyer(), proposal.price())
                ? Optional.empty() : Optional.of(Problem.BUYER_WITHOUT_MONEY);
    }

    public CompletableFuture<Sale> accept(Claim claim, Proposal proposal) {
        return sales.charge(proposal.buyer(), claim, proposal.price(), Sale.Kind.PROPOSAL, (connection, sale) ->
                EstateRepository.finishProposal(connection, proposal.id(), "ACCEPTED")).thenApply(sale -> {
                    if (proposal.turn() == Turn.SELLER) {
                        mail.notify(proposal.buyer(), "imobiliaria.aviso.aceita", about(claim, proposal),
                                unparsed("venda", String.valueOf(sale.id())));
                    }
                    return sale;
                });
    }

    /** O comprador já sabia o valor, mas não tinha o dinheiro na hora: a proposta continua valendo. */
    public void warnWithoutMoney(Claim claim, Proposal proposal) {
        mail.notify(proposal.buyer(), "imobiliaria.aviso.sem-dinheiro", about(claim, proposal));
    }

    /** Responde com outro valor, e a vez passa para o outro lado. */
    public CompletableFuture<Proposal> counter(Claim claim, Proposal proposal, double price) {
        Proposal changed = proposal.countered(price, claim.area().blocks(), expiry());
        return market.change(claim, connection -> {
            EstateRepository.update(connection, changed);
            return changed;
        }).thenApply(saved -> {
            market.proposals.put(saved.id(), saved);
            if (saved.turn() == Turn.BUYER) {
                mail.notify(saved.buyer(), "imobiliaria.aviso.contraproposta", about(claim, saved));
            } else {
                mail.notify(claim.owner(), "imobiliaria.aviso.contraproposta", about(claim, saved));
            }
            return saved;
        });
    }

    /** Quem vende recusa, ou quem compra desiste. */
    public CompletableFuture<Void> refuse(Claim claim, Proposal proposal, Turn side) {
        return finish(claim, proposal, side == Turn.SELLER ? "REFUSED" : "CANCELLED").thenRun(() -> {
            if (side == Turn.SELLER) {
                mail.notify(proposal.buyer(), "imobiliaria.aviso.recusada", about(claim, proposal));
            } else {
                mail.notify(claim.owner(), "imobiliaria.aviso.desistiu", about(claim, proposal));
            }
        });
    }

    private CompletableFuture<Void> finish(Claim claim, Proposal proposal, String status) {
        return market.change(claim, connection -> {
            EstateRepository.finishProposal(connection, proposal.id(), status);
            return (Void) null;
        }).thenRun(() -> market.proposals.remove(proposal.id()));
    }

    /** Encerra as propostas que ninguém respondeu a tempo. */
    void review(Instant now) {
        for (Proposal proposal : List.copyOf(market.proposals.values())) {
            Claim claim = context.claims().byId(proposal.claim()).orElse(null);
            if (claim == null) {
                // O banco já apagou a proposta junto com o terreno.
                market.proposals.remove(proposal.id());
            } else if (proposal.expiresAt().isBefore(now)) {
                Market.ignoreBusy(context, finish(claim, proposal, "EXPIRED").thenRun(() ->
                                mail.notify(proposal.buyer(), "imobiliaria.aviso.expirou", about(claim, proposal))),
                        "Falha ao encerrar a proposta " + proposal.id() + ".");
            }
        }
    }

    private Instant expiry() {
        return Instant.now().plus(market.settings().proposalTime());
    }

    private TagResolver about(Claim claim, Proposal proposal) {
        return TagResolver.resolver(unparsed("titulo", market.listing(claim.id())
                        .map(listing -> ListingService.title(claim, listing)).orElse(claim.name())),
                unparsed("terreno", claim.name()), unparsed("jogador", context.names().of(proposal.buyer())),
                unparsed("preco", payments.format(proposal.price())), unparsed("numero", String.valueOf(proposal.id())),
                unparsed("tempo", Durations.text(market.settings().proposalTime())));
    }
}
