package br.com.terralix.utils;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Um lugar anotado na própria entidade, que continua com ela depois de um reinício. Até a 1.13 as entidades não
 * guardam dados, então ele dura só até o servidor desligar.
 */
public final class SavedPlace {

    private static final boolean LASTING = Api.has("org.bukkit.persistence.PersistentDataContainer");

    private final Plugin plugin;
    private final String name;

    public SavedPlace(Plugin plugin, String name) {
        this.plugin = plugin;
        this.name = name;
    }

    /** Anota onde a entidade está agora. */
    public void save(Entity entity) {
        Location at = entity.getLocation();
        UUID world = entity.getWorld().getUID();
        long[] place = {world.getMostSignificantBits(), world.getLeastSignificantBits(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ()};
        if (LASTING) {
            entity.getPersistentDataContainer().set(new NamespacedKey(plugin, name), PersistentDataType.LONG_ARRAY, place);
        } else {
            entity.setMetadata(key(), new FixedMetadataValue(plugin, place));
        }
    }

    /** O lugar anotado, ou nulo se não há nenhum ou se o mundo dele não existe mais. */
    public @Nullable Location read(Entity entity) {
        long[] saved = LASTING
                ? entity.getPersistentDataContainer().get(new NamespacedKey(plugin, name), PersistentDataType.LONG_ARRAY)
                : entity.getMetadata(key()).stream().map(value -> (long[]) value.value()).findFirst().orElse(null);
        if (saved == null || saved.length != 5) {
            return null;
        }
        World world = entity.getServer().getWorld(new UUID(saved[0], saved[1]));
        return world == null ? null : new Location(world, saved[2] + 0.5, saved[3], saved[4] + 0.5);
    }

    private String key() {
        return "terralix-" + name;
    }
}
