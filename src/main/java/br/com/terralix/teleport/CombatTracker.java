package br.com.terralix.teleport;

import br.com.terralix.config.Settings;
import br.com.terralix.utils.Actors;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Lembra quem lutou há pouco tempo, para ninguém fugir de uma briga com um teleporte. */
public final class CombatTracker implements Listener {

    private final Map<UUID, Long> lastFight = new HashMap<>();
    private final Supplier<Settings> settings;

    public CombatTracker(Supplier<Settings> settings) {
        this.settings = settings;
    }

    /** Quanto falta para o jogador ser considerado fora de combate; zero se ele não está. */
    public Duration remaining(UUID player) {
        Long since = lastFight.get(player);
        if (since == null) {
            return Duration.ZERO;
        }
        Duration left = settings.get().teleport().combat().minusNanos(System.nanoTime() - since);
        return left.isPositive() ? left : Duration.ZERO;
    }

    void clear() {
        lastFight.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = Actors.responsible(event.getDamager());
        boolean monsters = settings.get().teleport().combatWithMonsters();
        if (event.getEntity() instanceof Player victim && !victim.equals(attacker)
                && (attacker != null || monsters && event.getDamager() instanceof LivingEntity)) {
            mark(victim);
        }
        if (attacker != null && !attacker.equals(event.getEntity())
                && (event.getEntity() instanceof Player || monsters && event.getEntity() instanceof Enemy)) {
            mark(attacker);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onDeath(PlayerDeathEvent event) {
        lastFight.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        lastFight.remove(event.getPlayer().getUniqueId());
    }

    private void mark(Player player) {
        lastFight.put(player.getUniqueId(), System.nanoTime());
    }
}
