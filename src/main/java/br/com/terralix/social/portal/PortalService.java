package br.com.terralix.social.portal;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.platform.Platform;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.social.visit.VisitTravel;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Moves;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Portais entre terrenos. Entrar no bloco de um deles começa uma visita. */
public final class PortalService implements Listener {

    public static final String MODULE = "portais";

    private record Position(UUID world, int x, int y, int z) {
    }

    private static final Duration PARTICLE_INTERVAL = Duration.ofMillis(500);

    /** Pelo id do terreno em que ficam. */
    private final Map<Long, List<Portal>> portals = new HashMap<>();
    private final Context context;
    private final VisitTravel travel;

    private @Nullable BukkitTask particles;

    public PortalService(Context context, VisitTravel travel) {
        this.context = context;
        this.travel = travel;
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(VisitBook.MODULE), this::start, this::stop);
    }

    private void start() {
        context.listen(this);
        particles = context.tasks().repeat(PARTICLE_INTERVAL, this::showParticles);
        context.logFailure(context.read(connection -> Sql.list(connection,
                "SELECT id, claim_id, target_claim_id, x, y, z FROM claim_portals", row -> new Portal(row.getLong(1),
                        row.getLong(2), row.getLong(3), row.getInt(4), row.getInt(5), row.getInt(6))))
                .thenAccept(all -> all.forEach(this::add)), "Falha ao ler os portais.");
    }

    private void stop() {
        HandlerList.unregisterAll(this);
        if (particles != null) {
            particles.cancel();
            particles = null;
        }
        portals.clear();
    }

    private void add(Portal portal) {
        portals.computeIfAbsent(portal.claim(), id -> new ArrayList<>()).add(portal);
    }

    public List<Portal> of(Claim claim) {
        return List.copyOf(portals.getOrDefault(claim.id(), List.of()));
    }

    public Optional<Portal> at(Location location) {
        Claim claim = context.claims().at(location);
        return claim == null ? Optional.empty() : of(claim).stream().filter(portal -> portal.x() == location.getBlockX()
                && portal.y() == location.getBlockY() && portal.z() == location.getBlockZ()).findFirst();
    }

    public CompletableFuture<Portal> create(Claim claim, Location at, Claim target, UUID actor) {
        return context.write(connection -> {
            long id = Sql.insert(connection, "INSERT INTO claim_portals (claim_id, target_claim_id, x, y, z, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?)", claim.id(), target.id(), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                    System.currentTimeMillis());
            AuditLog.insert(connection, new AuditLog.Entry(claim.id(), actor, "PORTAL_CREATED", AuditLog.Position.of(at),
                    "destino=" + target.id()));
            return new Portal(id, claim.id(), target.id(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }).whenComplete((portal, error) -> {
            if (error == null) {
                add(portal);
            }
        });
    }

    public CompletableFuture<Void> remove(Portal portal, UUID actor) {
        return context.write(connection -> {
            Sql.update(connection, "DELETE FROM claim_portals WHERE id = ?", portal.id());
            AuditLog.insert(connection, new AuditLog.Entry(portal.claim(), actor, "PORTAL_REMOVED", null,
                    "destino=" + portal.target()));
            return (Void) null;
        }).thenRun(() -> portals.getOrDefault(portal.claim(), new ArrayList<>()).remove(portal));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onMove(PlayerMoveEvent event) {
        if (Moves.changedBlock(event) && !portals.isEmpty()) {
            at(event.getTo()).flatMap(portal -> context.claims().byId(portal.target()))
                    .ifPresent(target -> travel.enterPortal(event.getPlayer(), target));
        }
    }

    private void showParticles() {
        portals.forEach((id, here) -> context.claims().byId(id).ifPresent(claim -> {
            World world = context.server().getWorld(claim.area().world());
            for (Portal portal : here) {
                // Quem encolheu o terreno pode ter deixado o portal de fora.
                if (world != null && world.isChunkLoaded(portal.x() >> 4, portal.z() >> 4)
                        && claim.area().contains(portal.x(), portal.z())) {
                    Platform.current().portalParticles(
                            new Location(world, portal.x() + 0.5, portal.y() + 1, portal.z() + 0.5));
                }
            }
        }));
    }
}
