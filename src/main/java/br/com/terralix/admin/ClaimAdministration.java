package br.com.terralix.admin;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.core.Context;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.realestate.Estate;
import br.com.terralix.storage.Sql;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/** O que a administração faz com os terrenos dos outros, passando por cima dos limites. */
public final class ClaimAdministration {

    /**
     * Um mundo que tem terrenos.
     *
     * @param name {@code null} se o servidor não carregou esse mundo
     */
    public record ClaimWorld(UUID id, @Nullable String name, int claims) {
    }

    /** Números do servidor inteiro. */
    public record Totals(int claims, int owners, long blocks, int members, int subdivisions, long rentals, long abandoned,
                         long visits, long logs, Map<Integer, Long> byLevel) {
    }

    private final Context context;
    private final RentalService rentals;
    private final Estate estate;
    private final InviteService invites;
    private final Runnable restart;

    /** @param restart relê os dados de todos os módulos */
    public ClaimAdministration(Context context, RentalService rentals, Estate estate, InviteService invites,
                               Runnable restart) {
        this.context = context;
        this.rentals = rentals;
        this.estate = estate;
        this.invites = invites;
        this.restart = restart;
    }

    /** Encerra os aluguéis, o leilão e as parcelas e tira o terreno do dono. Dá para restaurar pelo prazo dos abandonados. */
    public CompletableFuture<Void> remove(Claim claim, UUID admin, String reason) {
        return rentals.evictAll(claim, admin).thenCompose(ignored -> estate.release(claim, admin))
                .thenCompose(ignored -> context.claims().abandon(claim, admin))
                .thenRun(() -> {
                    invites.forget(claim.id());
                    record(claim, admin, "ADMIN_REMOVED", reason);
                });
    }

    public CompletableFuture<Void> transfer(Claim claim, UUID newOwner, UUID admin) {
        // Quem recebe o terreno não pode continuar alugando um pedaço dele.
        CompletableFuture<Void> freed = CompletableFuture.completedFuture(null);
        for (Rental rental : rentals.of(newOwner)) {
            if (rental.claim() == claim.id()) {
                freed = freed.thenCompose(ignored -> rentals.evict(claim, rental, admin));
            }
        }
        return freed.thenCompose(ignored -> estate.release(claim, admin)).thenCompose(ignored -> context.claims().forceTransfer(claim, newOwner, admin))
                .thenRun(() -> invites.forget(claim.id()));
    }

    /** Anota algo que não muda o terreno, como entrar nele. */
    public void record(Claim claim, UUID admin, String action, @Nullable String details) {
        context.audit().record(new AuditLog.Entry(claim.id(), admin, action, null, details));
    }

    /** Pares de terrenos que ocupam o mesmo lugar. O plugin não deixa criar, mas o banco pode ter sido editado. */
    public List<Map.Entry<Claim, Claim>> overlaps() {
        return context.claims().all().stream().sorted(Comparator.comparingLong(Claim::id))
                .flatMap(claim -> context.claims().overlapping(claim.area()).stream()
                        .filter(other -> other.id() > claim.id()).map(other -> Map.entry(claim, other))).toList();
    }

    public CompletableFuture<Totals> totals() {
        Collection<Claim> all = context.claims().all();
        return context.read(connection -> new Totals(all.size(), (int) all.stream().map(Claim::owner).distinct().count(),
                all.stream().mapToLong(claim -> claim.area().blocks()).sum(),
                all.stream().mapToInt(claim -> claim.members().size()).sum(),
                all.stream().mapToInt(claim -> claim.subdivisions().size()).sum(),
                Sql.number(connection, "SELECT COUNT(*) FROM rental_contracts "
                        + "WHERE status IN ('ACTIVE', 'PAYMENT_DUE', 'DEFAULTED', 'CLOSING')"),
                Sql.number(connection, "SELECT COUNT(*) FROM claims WHERE abandoned_at IS NOT NULL"),
                Sql.number(connection, "SELECT COUNT(*) FROM claim_visits"),
                Sql.number(connection, "SELECT COUNT(*) FROM claim_logs"),
                all.stream().collect(Collectors.groupingBy(Claim::level, TreeMap::new, Collectors.counting()))));
    }

    // Mundos

    public List<ClaimWorld> worlds() {
        return context.claims().all().stream().collect(Collectors.groupingBy(claim -> claim.area().world(),
                        Collectors.summingInt(claim -> 1))).entrySet().stream()
                .map(entry -> {
                    World world = context.server().getWorld(entry.getKey());
                    return new ClaimWorld(entry.getKey(), world == null ? null : world.getName(), entry.getValue());
                }).sorted(Comparator.comparing(ClaimWorld::claims).reversed()).toList();
    }

    /** Se os terrenos de um mundo cabem em outro sem cair em cima dos que já estão lá. */
    public boolean fits(UUID from, UUID to) {
        return context.claims().all().stream().map(Claim::area).filter(area -> area.world().equals(from))
                .allMatch(area -> context.claims().overlapping(
                        new ClaimArea(to, area.minX(), area.minZ(), area.maxX(), area.maxZ())).isEmpty());
    }

    /**
     * Passa para outro mundo tudo o que estava em um que sumiu. Serve para quando o mundo foi copiado
     * ou recriado, porque aí o servidor dá a ele um novo identificador.
     */
    public CompletableFuture<Void> reassign(UUID from, World to, UUID admin) {
        return context.write(connection -> {
            for (String table : List.of("claims", "claim_logs", "homes", "warps")) {
                Sql.update(connection, "UPDATE " + table + " SET world_uuid = ? WHERE world_uuid = ?", to.getUID(), from);
            }
            AuditLog.insert(connection, new AuditLog.Entry(null, admin, "WORLD_REASSIGNED", null,
                    from + " -> " + to.getName()));
            return (Void) null;
        }).thenRun(restart);
    }
}
