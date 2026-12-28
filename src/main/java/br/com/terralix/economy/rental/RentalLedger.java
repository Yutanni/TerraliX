package br.com.terralix.economy.rental;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.PermissionRules;
import br.com.terralix.permissions.RuleSubject;
import br.com.terralix.storage.SqlWork;
import br.com.terralix.utils.Durations;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/**
 * Os contratos e as ofertas na memória, e o único caminho para mudá-los. Uma mudança de contrato usa
 * a vez do terreno em {@link ClaimService#change}: duas nunca acontecem ao mesmo tempo, então o que foi
 * verificado antes de chamar continua valendo. Usado na thread principal.
 */
final class RentalLedger {

    /** Algo gravado junto com um contrato, como um pagamento. */
    @FunctionalInterface
    interface Extra {

        Extra NOTHING = (connection, rental) -> { };

        void run(Connection connection, Rental rental) throws SQLException;
    }

    private final Map<Long, RentalRepository.Offer> offers = new HashMap<>();
    /** Contratos em andamento, pelo id do subterreno. */
    private final Map<Long, Rental> rentals = new HashMap<>();
    /** Propostas sem resposta, pelo id do subterreno. */
    private final Map<Long, Rental> proposals = new HashMap<>();
    private final Context context;

    RentalLedger(Context context) {
        this.context = context;
    }

    /** Bloqueia até carregar, como os terrenos: os contratos decidem o que o dono pode mudar. */
    void activate() {
        deactivate();
        offers.putAll(context.database().query(RentalRepository::offers).join());
        Instant now = Instant.now();
        for (Rental rental : context.database().query(RentalRepository::open).join()) {
            if (rental.status() == RentalStatus.PENDING) {
                proposals.put(rental.subdivision(), rental);
            } else {
                rentals.put(rental.subdivision(), resume(rental, now));
            }
        }
    }

    /**
     * Um servidor que ficou desligado por mais de um intervalo não cobra de uma vez os vencimentos
     * que passaram: o contrato continua de onde estava.
     */
    private static Rental resume(Rental rental, Instant now) {
        Rental.State state = rental.state();
        Instant counted = now.minus(state.clock());
        boolean skipped = state.paidUntil().plus(rental.terms().period()).isBefore(counted);
        return skipped && rental.status() != RentalStatus.CLOSING && !rental.endsNext()
                ? rental.postponed(Duration.between(state.paidUntil(), counted)) : rental;
    }

    void deactivate() {
        offers.clear();
        rentals.clear();
        proposals.clear();
    }

    Optional<RentalRepository.Offer> offer(long subdivision) {
        return Optional.ofNullable(offers.get(subdivision));
    }

    Optional<Rental> rental(long subdivision) {
        return Optional.ofNullable(rentals.get(subdivision));
    }

    Optional<Rental> proposal(long subdivision) {
        return Optional.ofNullable(proposals.get(subdivision));
    }

    List<Rental> rentals() {
        return List.copyOf(rentals.values());
    }

    List<Rental> proposals() {
        return List.copyOf(proposals.values());
    }

    CompletableFuture<Void> saveOffer(Claim claim, Subdivision subdivision, RentalRepository.Offer offer, UUID actor,
                                      String action) {
        RentalTerms terms = offer.terms();
        return context.write(connection -> {
            RentalRepository.saveOffer(connection, subdivision.id(), offer);
            RentalRepository.log(connection, claim.id(), actor, action, "subterreno " + subdivision.id() + "; preço="
                    + terms.price() + "; prazo=" + Durations.text(terms.period()) + "; cobranças=" + terms.payments() + "; caução=" + terms.deposit());
            return (Void) null;
        }).thenRun(() -> offers.put(subdivision.id(), offer));
    }

    /** Guarda uma proposta no lugar da que estiver esperando. */
    CompletableFuture<Rental> propose(Rental draft, UUID actor) {
        Optional<Rental> old = proposal(draft.subdivision());
        return context.write(connection -> {
            if (old.isPresent()) {
                RentalRepository.finish(connection, old.get().id(), RentalStatus.CANCELLED);
            }
            RentalRepository.log(connection, draft.claim(), actor, "RENTAL_PROPOSED",
                    "subterreno " + draft.subdivision() + "; para=" + draft.tenant());
            return RentalRepository.insert(connection, draft);
        }).thenApply(saved -> {
            proposals.put(saved.subdivision(), saved);
            return saved;
        });
    }

    void forgetOffer(long subdivision) {
        offers.remove(subdivision);
        proposals.remove(subdivision);
    }

    CompletableFuture<Void> dropProposal(Rental proposal) {
        return context.write(connection -> {
            RentalRepository.finish(connection, proposal.id(), RentalStatus.CANCELLED);
            return (Void) null;
        }).thenRun(() -> proposals.remove(proposal.subdivision(), proposal));
    }

    /** Começa um contrato, que toma o lugar de qualquer proposta para o mesmo subterreno. */
    CompletableFuture<Rental> start(Claim claim, Rental draft, Extra extra) {
        Optional<Rental> proposal = proposal(draft.subdivision());
        return change(claim, draft, rules(draft), connection -> {
            if (proposal.isPresent() && proposal.get().tenant().equals(draft.tenant())) {
                // A proposta aceita vira o próprio contrato.
                RentalRepository.delete(connection, proposal.get().id());
            } else if (proposal.isPresent()) {
                RentalRepository.finish(connection, proposal.get().id(), RentalStatus.CANCELLED);
            }
            Rental saved = RentalRepository.insert(connection, draft);
            RentalRepository.log(connection, claim.id(), draft.tenant(), "RENTAL_STARTED", "subterreno " + draft.subdivision());
            extra.run(connection, saved);
            return saved;
        }).thenApply(saved -> {
            proposals.remove(saved.subdivision());
            return saved;
        });
    }

    /** Grava um contrato que mudou, com as permissões que a nova situação dá a cada um. */
    CompletableFuture<Rental> save(Claim claim, Rental rental, Extra extra) {
        return save(claim, rental, rules(rental), extra);
    }

    /** Tira o acesso de todos antes de esvaziar os baús. */
    CompletableFuture<Rental> lock(Claim claim, Rental rental) {
        return save(claim, rental, PermissionRules.NONE, Extra.NOTHING);
    }

    private CompletableFuture<Rental> save(Claim claim, Rental rental, PermissionRules rules, Extra extra) {
        return change(claim, rental, rules, connection -> {
            RentalRepository.update(connection, rental);
            extra.run(connection, rental);
            return rental;
        });
    }

    private CompletableFuture<Rental> change(Claim claim, Rental rental, PermissionRules players, SqlWork<Rental> saving) {
        PermissionRules old = claim.subdivision(rental.subdivision()).map(Subdivision::rules).orElse(PermissionRules.NONE);
        boolean sameRules = old.equals(merge(old, players));
        return context.claims().change(claim, () -> context.database().transaction(connection -> {
            Rental saved = saving.run(connection);
            if (!sameRules) {
                RentalRepository.saveRules(connection, saved, players);
            }
            return saved;
        }), (current, saved) -> current.withSubdivision(rental.subdivision(), subdivision -> subdivision.withRestricted(true)
                .withLeased(true).withRules(merge(subdivision.rules(), players)))).thenApply(saved -> {
            rentals.put(saved.subdivision(), saved);
            return saved;
        });
    }

    /** O lugar volta para o dono. */
    CompletableFuture<Void> finish(Claim claim, Rental rental, RentalStatus outcome, @Nullable UUID actor) {
        return context.claims().change(claim, () -> context.database().transaction(connection -> {
            RentalRepository.finish(connection, rental.id(), outcome);
            RentalRepository.saveRules(connection, rental, PermissionRules.NONE);
            RentalRepository.log(connection, rental.claim(), actor, "RENTAL_ENDED", "subterreno " + rental.subdivision()
                    + "; inquilino=" + rental.tenant() + "; " + outcome.name());
            return (Void) null;
        }), current -> current.withSubdivision(rental.subdivision(), subdivision ->
                subdivision.withLeased(false).withRules(subdivision.rules().withoutPlayers())))
                .thenRun(() -> rentals.remove(rental.subdivision()));
    }

    private PermissionRules rules(Rental rental) {
        PermissionRules rules = PermissionRules.NONE;
        for (Map.Entry<UUID, Set<ClaimAction>> entry
                : rental.access(context.settings().get().rental().suspendConstruction()).entrySet()) {
            RuleSubject subject = new RuleSubject.Player(entry.getKey());
            Set<ClaimAction> denied = EnumSet.allOf(ClaimAction.class);
            denied.removeAll(entry.getValue());
            rules = rules.with(subject, entry.getValue(), true).with(subject, denied, false);
        }
        return rules;
    }

    /** As regras dos cargos continuam guardadas para quando o contrato acabar. */
    private static PermissionRules merge(PermissionRules old, PermissionRules players) {
        Map<RuleSubject, Map<ClaimAction, Boolean>> all = new HashMap<>(old.withoutPlayers().bySubject());
        all.putAll(players.bySubject());
        return new PermissionRules(all);
    }
}
