package br.com.terralix.realestate;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.core.Context;
import br.com.terralix.storage.SqlWork;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * O que a imobiliária guarda na memória, igual ao banco. Os serviços mudam estes dados só depois que o
 * banco confirma. Usado na thread principal.
 */
final class Market {

    /** Anúncios, leilões e parcelas, pelo id do terreno. */
    final Map<Long, Listing> listings = new HashMap<>();
    final Map<Long, Auction> auctions = new HashMap<>();
    final Map<Long, Financing> financings = new HashMap<>();
    /** Propostas sem resposta, pelo número. */
    final Map<Long, Proposal> proposals = new HashMap<>();
    final List<Sale> sales = new ArrayList<>();
    final Map<UUID, Set<Long>> favorites = new HashMap<>();
    final Map<UUID, PropertyTaxes.Account> taxes = new HashMap<>();
    private final Context context;

    Market(Context context) {
        this.context = context;
    }

    /** Bloqueia até carregar, como os terrenos: um leilão ou uma parcela impede o dono de mudar o terreno. */
    void activate() {
        deactivate();
        EstateRepository.Snapshot saved = context.database().query(EstateRepository::load).join();
        saved.listings().forEach(listing -> listings.put(listing.claim(), listing));
        saved.proposals().forEach(proposal -> proposals.put(proposal.id(), proposal));
        saved.auctions().forEach(this::put);
        saved.financings().forEach(this::put);
        sales.addAll(saved.sales());
        favorites.putAll(saved.favorites());
        taxes.putAll(saved.taxes());
    }

    void deactivate() {
        auctions.keySet().forEach(claim -> context.claims().setPledged(claim, false));
        financings.keySet().forEach(claim -> context.claims().setPledged(claim, false));
        List.of(listings, auctions, financings, proposals, favorites, taxes).forEach(Map::clear);
        sales.clear();
    }

    EstateSettings settings() {
        return context.settings().get().estate();
    }

    /** Um terreno em leilão ou com parcelas não muda de tamanho nem de dono por outros caminhos. */
    void put(Auction auction) {
        auctions.put(auction.claim(), auction);
        context.claims().setPledged(auction.claim(), true);
    }

    void put(Financing financing) {
        financings.put(financing.claim(), financing);
        context.claims().setPledged(financing.claim(), true);
    }

    void removeAuction(long claim) {
        auctions.remove(claim);
        context.claims().setPledged(claim, financings.containsKey(claim));
    }

    void removeFinancing(long claim) {
        financings.remove(claim);
        context.claims().setPledged(claim, auctions.containsKey(claim));
    }

    /** O anúncio de um terreno, se ele ainda é de quem anunciou. */
    Optional<Listing> listing(long claim) {
        return Optional.ofNullable(listings.get(claim)).filter(listing ->
                context.claims().byId(claim).filter(c -> c.isOwnedBy(listing.seller())).isPresent());
    }

    List<Proposal> proposals(long claim) {
        return proposals.values().stream().filter(proposal -> proposal.claim() == claim)
                .sorted(Comparator.comparingDouble(Proposal::price).reversed()).toList();
    }

    /** Tira da memória o que {@link EstateRepository#withdraw} apagou. */
    Collection<Proposal> withdraw(long claim) {
        listings.remove(claim);
        List<Proposal> refused = proposals(claim);
        refused.forEach(proposal -> proposals.remove(proposal.id()));
        return refused;
    }

    /** Tira da memória o que {@link EstateRepository#close} apagou. */
    Collection<Proposal> close(long claim) {
        favorites.values().forEach(claims -> claims.remove(claim));
        return withdraw(claim);
    }

    Set<Long> favoritesOf(UUID player) {
        return favorites.computeIfAbsent(player, id -> new HashSet<>());
    }

    /** Grava algo sobre um terreno, na vez dele: duas mudanças do mesmo terreno nunca acontecem juntas. */
    <T> CompletableFuture<T> change(Claim claim, SqlWork<T> saving) {
        return context.claims().<T>change(claim, () -> context.database().transaction(saving), (current, saved) -> current);
    }

    /** Um trabalho da revisão, que tenta de novo na próxima vez se o terreno estiver ocupado com outra mudança. */
    static void ignoreBusy(Context context, CompletableFuture<?> work, String failure) {
        work.whenComplete((ignored, error) -> {
            if (error != null && !ClaimService.isBusy(error)) {
                context.logger().log(Level.SEVERE, failure, error);
            }
        });
    }
}
