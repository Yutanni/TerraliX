package br.com.terralix.protection;

import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.SavedPlace;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.CopperGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Impede que golems de cobre de fora mexam nos baús de um terreno. Eles passeiam sozinhos para dentro de
 * qualquer lugar, então o que conta é o lar do golem: onde ele apareceu, ou para onde foi levado pela guia
 * ou em um veículo por alguém que pode abrir os baús dali.
 */
final class GolemGuard implements Listener {

    private static final int INTERVAL = 20;
    /** Um golem usa um baú a até dois blocos dele, sem contar os blocos dos dois. */
    private static final int REACH = 3;

    private final Plugin plugin;
    private final ClaimGuard guard;
    private final Supplier<Settings> settings;
    private final NamespacedKey homeKey;
    private final Set<UUID> scared = new HashSet<>();
    private boolean warned;

    GolemGuard(Plugin plugin, ClaimGuard guard, Supplier<Settings> settings) {
        this.plugin = plugin;
        this.guard = guard;
        this.settings = settings;
        this.homeKey = new NamespacedKey(plugin, "lar");
    }

    void start() {
        warned = Platform.current().onGolemTransport(plugin, this, EventPriority.LOW, this::denies);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::check, INTERVAL, INTERVAL);
    }

    private boolean denies(CopperGolem golem, Location chest) {
        return settings.get().protection().hoppers() && guard.invades(home(golem), chest);
    }

    private void check() {
        Set<UUID> before = Set.copyOf(scared);
        scared.clear();
        for (World world : plugin.getServer().getWorlds()) {
            for (CopperGolem golem : world.getEntitiesByClass(CopperGolem.class)) {
                home(golem);
                if (!warned) {
                    scare(golem, before.contains(golem.getUniqueId()));
                }
            }
        }
    }

    /**
     * Para servidores que não avisam quando um golem escolhe um baú. Ele fica três segundos com o baú
     * aberto antes de pegar ou guardar algo, e assustado ele desiste.
     */
    private void scare(CopperGolem golem, boolean before) {
        if (nearDeniedChest(golem)) {
            scared.add(golem.getUniqueId());
            golem.setMemory(MemoryKey.IS_PANICKING, true);
        } else if (before) {
            golem.setMemory(MemoryKey.IS_PANICKING, null);
        }
    }

    /** O lar do golem. Um que ainda não tinha passa a morar onde está. */
    private Location home(CopperGolem golem) {
        Location now = golem.getLocation();
        Location home = SavedPlace.read(golem, homeKey);
        if (home == null || isTakenByTrusted(golem, now)) {
            SavedPlace.save(golem, homeKey);
            return now;
        }
        return home;
    }

    private boolean isTakenByTrusted(CopperGolem golem, Location now) {
        Player carrier = golem.isLeashed() && golem.getLeashHolder() instanceof Player holder ? holder
                : golem.getVehicle() == null ? null : golem.getVehicle().getPassengers().stream()
                        .filter(Player.class::isInstance).map(Player.class::cast).findFirst().orElse(null);
        return carrier != null && !guard.deniesQuietly(carrier, now, ClaimAction.CONTAINER);
    }

    private boolean nearDeniedChest(CopperGolem golem) {
        Block center = golem.getLocation().getBlock();
        for (int x = -REACH; x <= REACH; x++) {
            for (int z = -REACH; z <= REACH; z++) {
                for (int y = -REACH; y <= REACH; y++) {
                    Block block = center.getRelative(x, y, z);
                    if (isChest(block.getType()) && denies(golem, block.getLocation())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isChest(Material type) {
        return type == Material.CHEST || type == Material.TRAPPED_CHEST || Tag.COPPER_CHESTS.isTagged(type);
    }
}
