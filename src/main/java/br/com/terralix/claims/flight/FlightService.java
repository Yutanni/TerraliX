package br.com.terralix.claims.flight;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.claims.Perk;
import br.com.terralix.commands.Permissions;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.platform.Platform;
import br.com.terralix.players.PlayersModule;
import br.com.terralix.teleport.CombatTracker;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Moves;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Deixa voar quem pediu com {@code /terreno voar}, só onde pode. Quem sai do terreno voando desce sem
 * se machucar. O voo dado por outro plugin ou pelo modo criativo não é tocado.
 */
public final class FlightService implements Module, Listener {

    public static final String MODULE = "voo";

    private static final boolean PASSABLE = Api.has(Block.class, "isPassable");

    /** Por que alguém não pode voar em um terreno. */
    public enum Problem { NOT_A_MEMBER, LEVEL, COMBAT }

    private static final String WISH = "voar";
    private static final String YES = "sim";
    private static final String NO = "nao";
    private static final Duration CHECK = Duration.ofSeconds(1);

    /** Quem voa por causa deste módulo. */
    private final Set<UUID> flying = new HashSet<>();
    /** Quem perdeu o voo no ar e ainda não tocou o chão. */
    private final Set<UUID> landing = new HashSet<>();
    private final Context context;
    private final CombatTracker combat;

    private @Nullable BukkitTask clock;

    public FlightService(Context context, CombatTracker combat) {
        this.context = context;
        this.combat = combat;
    }

    @Override
    public String id() {
        return MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID, PlayersModule.ID);
    }

    @Override
    public void enable() {
        context.listen(this);
        clock = context.tasks().repeat(CHECK, this::review);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
        for (UUID id : List.copyOf(flying)) {
            Player player = context.server().getPlayer(id);
            if (player != null) {
                revoke(player);
            }
        }
        flying.clear();
        landing.clear();
    }

    /** Se o jogador pediu para voar. Continua valendo depois que ele sai do servidor. */
    public boolean isWanted(Player player) {
        return context.players().get(player.getUniqueId(), WISH).equals(Optional.of(YES));
    }

    public CompletableFuture<Void> setWanted(Player player, boolean wanted) {
        return context.players().set(player.getUniqueId(), WISH, wanted ? YES : NO)
                .thenRun(() -> update(player, player.getLocation()));
    }

    public Optional<Problem> check(Player player, Claim claim) {
        Settings settings = context.settings().get();
        if (!claim.roleOf(player.getUniqueId()).isAtLeast(settings.flight().role())) {
            return Optional.of(Problem.NOT_A_MEMBER);
        }
        boolean released = settings.levels().stream().noneMatch(level -> level.perks().contains(Perk.FLIGHT))
                || settings.level(claim.level()).perks().contains(Perk.FLIGHT);
        if (!released && !player.hasPermission(Permissions.FLIGHT_ANY_LEVEL)) {
            return Optional.of(Problem.LEVEL);
        }
        return combat.remaining(player.getUniqueId()).isPositive() ? Optional.of(Problem.COMBAT) : Optional.empty();
    }

    /** O nível que libera o voo, se ele não vale desde o primeiro. */
    public Optional<Settings.Level> requiredLevel() {
        return context.settings().get().levels().stream().filter(level -> level.perks().contains(Perk.FLIGHT)).findFirst();
    }

    private void update(Player player, Location at) {
        Claim claim = context.claims().at(at);
        boolean allowed = claim != null && player.hasPermission(Permissions.FLIGHT) && isWanted(player)
                && check(player, claim).isEmpty();
        if (!allowed) {
            revoke(player);
        } else if (isGrounded(player) && !player.getAllowFlight()) {
            player.setAllowFlight(true);
            flying.add(player.getUniqueId());
            landing.remove(player.getUniqueId());
            tell(player, "voo.pode");
        }
    }

    /** Os outros modos de jogo já têm voo próprio. */
    private static boolean isGrounded(Player player) {
        return player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE;
    }

    private void revoke(Player player) {
        if (!flying.remove(player.getUniqueId()) || !isGrounded(player)) {
            return;
        }
        if (player.isFlying()) {
            landing.add(player.getUniqueId());
            tell(player, "voo.acabou");
        }
        player.setFlying(false);
        player.setAllowFlight(false);
    }

    private void tell(Player player, String key) {
        Platform.current().actionBar(player, context.messages().get().get(key, unparsed("jogador", player.getName())));
    }

    /** Percebe o que muda sem a pessoa andar: uma briga, o cargo que ela perdeu ou o terreno que sumiu. */
    private void review() {
        for (Player player : context.server().getOnlinePlayers()) {
            if (flying.contains(player.getUniqueId()) || isWanted(player)) {
                update(player, player.getLocation());
            }
            if (landing.contains(player.getUniqueId()) && player.getFallDistance() == 0
                    && isFloor(player.getLocation().subtract(0, 0.1, 0).getBlock())) {
                landing.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onMove(PlayerMoveEvent event) {
        if (Moves.changedBlock(event) && (flying.contains(event.getPlayer().getUniqueId()) || isWanted(event.getPlayer()))) {
            update(event.getPlayer(), event.getTo());
        }
    }

    /** O jogo refaz os poderes do jogador logo depois destes eventos, então a verificação espera um pouco. */
    private void updateSoon(Player player) {
        context.tasks().later(Duration.ofMillis(50), () -> {
            if (player.isOnline()) {
                update(player, player.getLocation());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        updateSoon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onRespawn(PlayerRespawnEvent event) {
        flying.remove(event.getPlayer().getUniqueId());
        landing.remove(event.getPlayer().getUniqueId());
        updateSoon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onGameMode(PlayerGameModeChangeEvent event) {
        flying.remove(event.getPlayer().getUniqueId());
        updateSoon(event.getPlayer());
    }

    /** Quem saiu do servidor voando volta no mesmo lugar, sem chão embaixo. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Claim claim = context.claims().at(player.getLocation());
        if (claim != null && player.hasPermission(Permissions.FLIGHT) && check(player, claim).isEmpty()) {
            landing.add(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        revoke(event.getPlayer());
        landing.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && landing.remove(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private static boolean isFloor(Block block) {
        return PASSABLE ? !block.isPassable() : block.getType().isSolid();
    }
}
