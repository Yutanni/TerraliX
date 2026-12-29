package br.com.terralix.utils;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.jspecify.annotations.Nullable;

/** Um lugar anotado na própria entidade, que continua com ela depois de um reinício. */
public final class SavedPlace {

    private SavedPlace() {
    }

    /** Anota onde a entidade está agora. */
    public static void save(Entity entity, NamespacedKey key) {
        Location at = entity.getLocation();
        UUID world = entity.getWorld().getUID();
        entity.getPersistentDataContainer().set(key, PersistentDataType.LONG_ARRAY, new long[] {
                world.getMostSignificantBits(), world.getLeastSignificantBits(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ()});
    }

    /** O lugar anotado, ou nulo se não há nenhum ou se o mundo dele não existe mais. */
    public static @Nullable Location read(Entity entity, NamespacedKey key) {
        long[] saved = entity.getPersistentDataContainer().get(key, PersistentDataType.LONG_ARRAY);
        if (saved == null || saved.length != 5) {
            return null;
        }
        World world = entity.getServer().getWorld(new UUID(saved[0], saved[1]));
        return world == null ? null : new Location(world, saved[2] + 0.5, saved[3], saved[4] + 0.5);
    }
}
