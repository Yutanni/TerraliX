package br.com.terralix.permissions.member;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.RuleSubject;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/**
 * Altera cargos e regras de permissão. Quem chama já verificou, com
 * {@link br.com.terralix.permissions.ClaimAccess}, se o autor pode fazer isso.
 */
public final class MemberService {

    private final ClaimService claims;
    private final MemberRepository repository;

    public MemberService(ClaimService claims, MemberRepository repository) {
        this.claims = claims;
        this.repository = repository;
    }

    public CompletableFuture<Void> setRole(Claim claim, UUID player, ClaimRole role, UUID actor) {
        if (!claim.members().containsKey(player) || !ClaimRole.ASSIGNABLE.contains(role)) {
            throw new IllegalArgumentException(player + " não pode virar " + role);
        }
        return claims.change(claim, () -> repository.setRole(claim.id(), player, role, actor),
                c -> c.withMember(player, role));
    }

    /** Tira o cargo e as regras individuais. Também serve para quem só tinha regras. */
    public CompletableFuture<Void> remove(Claim claim, UUID player, UUID actor) {
        return claims.change(claim, () -> repository.remove(claim.id(), player, actor), c -> c.without(player));
    }

    /**
     * @param subdivision {@code null} para o terreno inteiro
     * @param allowed     {@code null} volta ao padrão
     */
    public CompletableFuture<Void> setRules(Claim claim, @Nullable Subdivision subdivision, RuleSubject subject,
                                            Collection<ClaimAction> actions, @Nullable Boolean allowed, UUID actor) {
        Long id = subdivision == null ? null : subdivision.id();
        return claims.change(claim, () -> repository.setRules(claim.id(), id, subject, actions, allowed, actor),
                c -> id == null
                        ? c.withRules(c.rules().with(subject, actions, allowed))
                        : c.withSubdivision(id, s -> s.withRules(s.rules().with(subject, actions, allowed))));
    }
}
