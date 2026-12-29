package br.com.terralix.platform;

import br.com.terralix.utils.SavedPlace;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Explosive;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Anota onde surgiu cada bloco que cai e cada explosivo, o que o Paper já faz sozinho. Sem isso, uma TNT
 * empurrada para dentro de um terreno pareceria ter nascido nele.
 */
final class Origins implements Listener {

    private final NamespacedKey key;

    Origins(Plugin plugin) {
        key = new NamespacedKey(plugin, "origem");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onSpawn(EntitySpawnEvent event) {
        remember(event.getEntity());
    }

    /** Tem uma lista de ouvintes só dele. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onLaunch(ProjectileLaunchEvent event) {
        remember(event.getEntity());
    }

    private void remember(Entity entity) {
        if (entity instanceof Explosive || entity instanceof FallingBlock) {
            SavedPlace.save(entity, key);
        }
    }

    @Nullable Location of(Entity entity) {
        return SavedPlace.read(entity, key);
    }
}
