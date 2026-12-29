package br.com.terralix.teleport;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.commands.Permissions;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.economy.EconomyGateway;
import br.com.terralix.economy.Payments;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Tasks;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Leva jogadores de um lugar a outro. Todo teleporte do plugin passa por aqui, então as regras de
 * espera, combate, intervalo, mundos, terrenos, preço e segurança valem para todos.
 */
public final class TeleportService implements Listener {

    private static final Duration CHECK_INTERVAL = Duration.ofMillis(250);
    /** Quanto o jogador pode se mexer sem cancelar. Olhar em volta nunca cancela. */
    private static final double TOLERANCE_SQUARED = 0.3 * 0.3;

    /** Um jogador parado, esperando a hora de ir. */
    private static final class Waiting {

        private final Location from;
        private long checksLeft;
        private @Nullable BukkitTask task;

        private Waiting(Location from, long checksLeft) {
            this.from = from;
            this.checksLeft = checksLeft;
        }
    }

    private final Map<UUID, Waiting> waiting = new HashMap<>();
    private final Set<UUID> leaving = new HashSet<>();
    private final CooldownTracker cooldowns;
    private final CombatTracker combat;
    private final SafeLocationFinder finder;
    private final WorldAccess world;
    private final ClaimService claims;
    private final ClaimAccess access;
    private final EconomyGateway economy;
    private final Payments payments;
    private final Tasks tasks;
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;
    private final Logger logger;

    public TeleportService(CooldownTracker cooldowns, CombatTracker combat, WorldAccess world, ClaimService claims,
                           ClaimAccess access, EconomyGateway economy, Payments payments, Tasks tasks,
                           Supplier<Settings> settings, Supplier<Messages> messages, Logger logger) {
        this.cooldowns = cooldowns;
        this.combat = combat;
        this.finder = new SafeLocationFinder(world);
        this.world = world;
        this.claims = claims;
        this.access = access;
        this.economy = economy;
        this.payments = payments;
        this.tasks = tasks;
        this.settings = settings;
        this.messages = messages;
        this.logger = logger;
    }

    void clear() {
        waiting.values().forEach(TeleportService::stop);
        waiting.clear();
        leaving.clear();
        cooldowns.clear();
    }

    /** Começa a espera e avisa o jogador de tudo, inclusive se o teleporte for recusado. */
    public void start(Player player, Trip trip) {
        if (leaving.contains(player.getUniqueId())) {
            return;
        }
        stopWaiting(player.getUniqueId());
        if (!mayLeave(player, trip)) {
            return;
        }
        Duration warmup = settings.get().teleport().warmup();
        if (trip.forced() || warmup.isZero() || player.hasPermission(Permissions.TELEPORT_INSTANT)) {
            go(player, trip);
            return;
        }
        Waiting wait = new Waiting(player.getLocation(), warmup.dividedBy(CHECK_INTERVAL));
        waiting.put(player.getUniqueId(), wait);
        send(player, "teleporte.esperando", unparsed("segundos", String.valueOf(warmup.toSeconds())));
        wait.task = tasks.repeat(CHECK_INTERVAL, () -> check(player, trip, wait));
    }

    /** Cancela a espera de um jogador. @return falso se ele não estava esperando */
    public boolean cancel(Player player) {
        return stopWaiting(player.getUniqueId());
    }

    private void check(Player player, Trip trip, Waiting wait) {
        if (!stayed(player.getLocation(), wait.from, trip)) {
            stopWaiting(player.getUniqueId());
            send(player, "teleporte.cancelado.andou");
        } else if (--wait.checksLeft <= 0) {
            stopWaiting(player.getUniqueId());
            if (mayLeave(player, trip)) {
                go(player, trip);
            }
        }
    }

    private static boolean stayed(Location now, Location from, Trip trip) {
        if (!now.getWorld().equals(from.getWorld())) {
            return false;
        }
        return now.distanceSquared(from) <= TOLERANCE_SQUARED || trip.inBlock() && now.getBlockX() == from.getBlockX()
                && now.getBlockY() == from.getBlockY() && now.getBlockZ() == from.getBlockZ();
    }

    private boolean stopWaiting(UUID player) {
        Waiting wait = waiting.remove(player);
        if (wait != null) {
            stop(wait);
        }
        return wait != null;
    }

    private static void stop(Waiting wait) {
        if (wait.task != null) {
            wait.task.cancel();
        }
    }

    /** O que não depende do destino. */
    private boolean mayLeave(Player player, Trip trip) {
        if (trip.forced()) {
            return true;
        }
        Duration fighting = combat.remaining(player.getUniqueId());
        if (fighting.isPositive()) {
            return refuse(player, "combate", unparsed("tempo", Durations.text(fighting)));
        }
        Duration cooling = player.hasPermission(Permissions.TELEPORT_INSTANT)
                ? Duration.ZERO : cooldowns.remaining(player.getUniqueId(), trip.cooldownKey());
        if (cooling.isPositive()) {
            return refuse(player, "intervalo", unparsed("tempo", Durations.text(cooling)));
        }
        return isWorldOpen(player, player.getWorld()) && canPay(player, trip.price());
    }

    private boolean isWorldOpen(Player player, World where) {
        return !settings.get().teleport().blockedWorlds().contains(where.getName()) || refuse(player, "mundo");
    }

    private boolean canPay(Player player, double price) {
        if (price <= 0) {
            return true;
        }
        if (!economy.isAvailable()) {
            return refuse(player, "sem-economia");
        }
        return economy.has(player.getUniqueId(), price)
                || refuse(player, "dinheiro", unparsed("preco", economy.format(price)));
    }

    private boolean refuse(Player player, String reason, TagResolver... placeholders) {
        send(player, "teleporte.recusado." + reason, placeholders);
        return false;
    }

    private void go(Player player, Trip trip) {
        Optional<Location> found = trip.destination().get();
        if (found.isEmpty()) {
            refuse(player, "destino");
            return;
        }
        Location wanted = found.get();
        if (!mayArrive(player, trip, wanted)) {
            return;
        }
        int radius = settings.get().teleport().searchRadius();
        leaving.add(player.getUniqueId());
        world.load(wanted, radius)
                .thenComposeAsync(ignored -> move(player, trip, wanted, radius), tasks.main())
                .handleAsync((moved, error) -> {
                    leaving.remove(player.getUniqueId());
                    if (error != null) {
                        logger.log(Level.SEVERE, "Falha ao teleportar " + player.getName() + ".", error);
                        refuse(player, "servidor");
                    } else if (moved) {
                        arrive(player, trip);
                    }
                    return null;
                }, tasks.main()).exceptionally(error -> {
                    logger.log(Level.SEVERE, "Falha ao receber quem se teleportou: " + player.getName() + ".", error);
                    return null;
                });
    }

    /** @return falso se o jogador já foi avisado de que não vai */
    private CompletableFuture<Boolean> move(Player player, Trip trip, Location wanted, int radius) {
        CompletableFuture<Boolean> no = CompletableFuture.completedFuture(false);
        if (!player.isOnline() || player.isDead()) {
            return no;
        }
        boolean flying = player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
        Optional<Location> safe = flying ? Optional.of(wanted) : finder.find(wanted, radius);
        if (safe.isEmpty()) {
            refuse(player, "perigo");
            return no;
        }
        // O lugar seguro pode ter caído do outro lado de uma divisa.
        if (!mayArrive(player, trip, safe.get())) {
            return no;
        }
        UUID id = player.getUniqueId();
        double price = trip.forced() ? 0 : trip.price();
        if (price > 0 && !economy.withdraw(id, price)) {
            refuse(player, "dinheiro", unparsed("preco", economy.format(price)));
            return no;
        }
        return Payments.attempt(() -> world.move(player, safe.get())).handleAsync((moved, error) -> {
            if (Boolean.TRUE.equals(moved)) {
                if (price > 0) {
                    send(player, "teleporte.pagou", unparsed("preco", economy.format(price)));
                }
                return true;
            }
            payments.give(id, price, "teleporte que falhou");
            if (error != null) {
                throw new CompletionException(error);
            }
            refuse(player, "servidor");
            return false;
        }, tasks.main());
    }

    private boolean mayArrive(Player player, Trip trip, Location destination) {
        if (trip.forced()) {
            return true;
        }
        if (!isWorldOpen(player, destination.getWorld())) {
            return false;
        }
        Claim claim = claims.at(destination);
        if (claim == null) {
            return true;
        }
        if (access.isBarred(player, claim)) {
            return refuse(player, "bloqueado", unparsed("terreno", claim.name()));
        }
        return settings.get().teleport().intoPrivateClaims() || access.mayArrive(player, claim, trip.host())
                || refuse(player, "terreno", unparsed("terreno", claim.name()));
    }

    private void arrive(Player player, Trip trip) {
        Duration cooldown = trip.cooldown() == null
                ? settings.get().teleport().cooldowns().get(trip.kind()) : trip.cooldown();
        if (!trip.forced()) {
            cooldowns.start(player.getUniqueId(), trip.cooldownKey(), cooldown);
        }
        trip.arrived().run();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getFinalDamage() > 0
                && stopWaiting(player.getUniqueId())) {
            send(player, "teleporte.cancelado.dano");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        stopWaiting(event.getPlayer().getUniqueId());
        leaving.remove(event.getPlayer().getUniqueId());
    }

    private void send(Player player, String key, TagResolver... placeholders) {
        messages.get().send(player, key, placeholders);
    }
}
