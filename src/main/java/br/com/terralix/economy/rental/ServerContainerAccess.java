package br.com.terralix.economy.rental;

import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.Materials;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.InventoryHolder;

/** Usa o mundo de verdade, que o MockBukkit não simula por inteiro. */
public final class ServerContainerAccess implements ContainerAccess {

    private static final Set<Material> DECORATION = Materials.matching("LECTERN|JUKEBOX");

    @Override
    public CompletableFuture<List<Container>> containers(World world, Subdivision.Box box, int chunkX, int chunkZ) {
        return Platform.current().load(world, chunkX, chunkZ, false).thenApply(chunk -> {
            List<Container> found = new ArrayList<>();
            for (BlockState state : Platform.current().tiles(chunk,
                    block -> box.contains(block.getX(), block.getY(), block.getZ()))) {
                // Um livro no atril ou um disco na jukebox é decoração, como o que está em uma moldura.
                if (state instanceof InventoryHolder holder && !DECORATION.contains(state.getType())) {
                    // Cada metade de um baú duplo entra por conta própria, porque a outra pode estar fora do lugar.
                    found.add(new Container(state.getLocation(),
                            state instanceof Chest chest ? chest.getBlockInventory() : holder.getInventory()));
                }
            }
            for (Entity entity : chunk.getEntities()) {
                Location at = entity.getLocation();
                if (entity instanceof InventoryHolder holder && !(entity instanceof LivingEntity)
                        && box.contains(at.getBlockX(), at.getBlockY(), at.getBlockZ())) {
                    found.add(new Container(at, holder.getInventory()));
                }
            }
            return found;
        });
    }
}
