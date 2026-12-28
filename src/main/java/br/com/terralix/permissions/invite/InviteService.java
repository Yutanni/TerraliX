package br.com.terralix.permissions.invite;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimRole;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Regras dos convites. Os que estão em aberto ficam na memória e no banco, então sobrevivem a um
 * reinício. Todos os métodos devem ser chamados na thread principal, e os futuros devolvidos
 * também terminam nela.
 */
public final class InviteService {

    public enum Problem { ALREADY_MEMBER, ALREADY_INVITED, TOO_MANY_PENDING, MEMBERS_FULL }

    private record Target(long claim, UUID player) {
    }

    private final Map<Long, Invite> pending = new TreeMap<>();
    /** Convites que o banco ainda não confirmou. */
    private final Set<Target> sending = new HashSet<>();
    private final ClaimService claims;
    private final InviteRepository repository;
    private final Supplier<Settings> settings;
    private final Executor mainThread;

    private boolean active;

    public InviteService(ClaimService claims, InviteRepository repository, Supplier<Settings> settings,
                         Executor mainThread) {
        this.claims = claims;
        this.repository = repository;
        this.settings = settings;
        this.mainThread = mainThread;
    }

    /** Carrega os convites em aberto, bloqueando até terminar. */
    void activate() {
        pending.clear();
        repository.loadPending().join().forEach(invite -> pending.put(invite.id(), invite));
        active = true;
    }

    void deactivate() {
        active = false;
        pending.clear();
    }

    /** Falso quando o módulo de membros está desligado. */
    public boolean isActive() {
        return active;
    }

    public List<Invite> forPlayer(UUID player) {
        return pending.values().stream()
                .filter(invite -> invite.player().equals(player) && isValid(invite))
                .toList();
    }

    public List<Invite> forClaim(long claim) {
        return pending.values().stream().filter(invite -> invite.claim() == claim && isValid(invite)).toList();
    }

    /** O convite em aberto de um jogador, ou vazio se ele não existe, expirou ou é de outra pessoa. */
    public Optional<Invite> find(long id, UUID player) {
        return forPlayer(player).stream().filter(invite -> invite.id() == id).findFirst();
    }

    public CompletableFuture<List<Invite>> history(Claim claim, int limit) {
        return repository.history(claim.id(), limit).thenApplyAsync(Function.identity(), mainThread);
    }

    public Optional<Problem> check(Claim claim, UUID player) {
        if (claim.roleOf(player) != ClaimRole.VISITOR) {
            return Optional.of(Problem.ALREADY_MEMBER);
        }
        List<Invite> open = forClaim(claim.id());
        long unconfirmed = sending.stream().filter(target -> target.claim() == claim.id()).count();
        if (open.stream().anyMatch(invite -> invite.player().equals(player))
                || sending.contains(new Target(claim.id(), player))) {
            return Optional.of(Problem.ALREADY_INVITED);
        }
        if (open.size() + unconfirmed >= settings.get().invites().maxPending()) {
            return Optional.of(Problem.TOO_MANY_PENDING);
        }
        if (claim.members().size() + open.size() + unconfirmed >= maxMembers(claim)) {
            return Optional.of(Problem.MEMBERS_FULL);
        }
        return Optional.empty();
    }

    /** @throws IllegalArgumentException se {@link #check} recusar o pedido */
    public CompletableFuture<Invite> send(Claim claim, UUID player, ClaimRole role, UUID invitedBy) {
        Optional<Problem> problem = check(claim, player);
        if (problem.isPresent()) {
            throw new IllegalArgumentException("Convite recusado: " + problem.get());
        }
        Target target = new Target(claim.id(), player);
        sending.add(target);
        Instant now = Instant.now();
        return repository.insert(claim.id(), player, invitedBy, role, now, now.plus(settings.get().invites().expiration()))
                .whenCompleteAsync((invite, error) -> {
                    sending.remove(target);
                    if (error != null || !active) {
                        return;
                    }
                    boolean sameOwner = claims.byId(claim.id()).filter(c -> c.isOwnedBy(claim.owner())).isPresent();
                    pending.put(invite.id(), invite);
                    if (!sameOwner) {
                        cancel(invite);
                    }
                }, mainThread);
    }

    /** Se ainda cabe um membro. O nível ou a lista podem ter mudado depois do convite. */
    public boolean hasRoom(Claim claim) {
        return claim.members().size() < maxMembers(claim);
    }

    public CompletableFuture<Void> accept(Invite invite) {
        Claim claim = claims.byId(invite.claim()).orElseThrow();
        return claims.change(claim, () -> repository.accept(invite), c -> c.withMember(invite.player(), invite.role()))
                .thenRun(() -> pending.remove(invite.id()));
    }

    public CompletableFuture<Void> decline(Invite invite) {
        return resolve(List.of(invite), Invite.Status.DECLINED);
    }

    public CompletableFuture<Void> cancel(Invite invite) {
        return resolve(List.of(invite), Invite.Status.CANCELLED);
    }

    /** Cancela os convites feitos por quem saiu do terreno ou perdeu o cargo que permitia convidar. */
    public CompletableFuture<Void> cancelFrom(long claim, UUID invitedBy) {
        return resolve(pending.values().stream()
                .filter(invite -> invite.claim() == claim && invite.invitedBy().equals(invitedBy))
                .toList(), Invite.Status.CANCELLED);
    }

    /**
     * Esquece os convites de um terreno que mudou de dono ou deixou de existir. No banco, eles são
     * cancelados junto com a própria mudança.
     */
    public void forget(long claim) {
        pending.values().removeIf(invite -> invite.claim() == claim);
    }

    /** Marca os convites vencidos. @return os que venceram desde a última vez */
    CompletableFuture<List<Invite>> expire() {
        Instant now = Instant.now();
        List<Invite> expired = pending.values().stream().filter(invite -> invite.isExpired(now)).toList();
        return resolve(expired, Invite.Status.EXPIRED).thenApply(ignored -> expired);
    }

    private CompletableFuture<Void> resolve(List<Invite> invites, Invite.Status status) {
        if (invites.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        List<Invite> resolved = new ArrayList<>(invites);
        return repository.resolve(resolved, status)
                .thenRunAsync(() -> resolved.forEach(invite -> pending.remove(invite.id())), mainThread);
    }

    private boolean isValid(Invite invite) {
        return !invite.isExpired(Instant.now()) && claims.byId(invite.claim()).isPresent();
    }

    private int maxMembers(Claim claim) {
        return settings.get().limits(claim).maxMembers();
    }
}
