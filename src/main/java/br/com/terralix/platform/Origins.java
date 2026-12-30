package br.com.terralix.platform;

import br.com.terralix.utils.SavedPlace;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Explosive;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Anota onde surgiu cada bloco que cai e cada explosivo, o que o Paper já faz sozinho. Sem isso, uma TNT
 * empurrada para dentro de um terreno pareceria ter nascido nele.
 */
final class Origins implements Listener {

    private final SavedPlace place;

    Origins(Plugin plugin) {
        place = new SavedPlace(plugin, "origem");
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

    /** Nas versões antigas, um bloco que começa a cair só avisa por aqui, ao sair do lugar. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    void onFall(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof FallingBlock && place.read(event.getEntity()) == null) {
            remember(event.getEntity());
        }
    }

    private void remember(Entity entity) {
        if (entity instanceof Explosive || entity instanceof FallingBlock) {
            place.save(entity);
        }
    }

    @Nullable Location of(Entity entity) {
        return place.read(entity);
    }
}
