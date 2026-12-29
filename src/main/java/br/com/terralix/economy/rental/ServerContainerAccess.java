package br.com.terralix.economy.rental;

import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.platform.Platform;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.Jukebox;
import org.bukkit.block.Lectern;
import org.bukkit.entity.ChestBoat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.InventoryHolder;

/** Usa o mundo de verdade, que o MockBukkit não simula por inteiro. */
public final class ServerContainerAccess implements ContainerAccess {

    @Override
    public CompletableFuture<List<Container>> containers(World world, Subdivision.Box box, int chunkX, int chunkZ) {
        return Platform.current().load(world, chunkX, chunkZ, false).thenApply(chunk -> {
            List<Container> found = new ArrayList<>();
            for (BlockState state : Platform.current().tiles(chunk,
                    block -> box.contains(block.getX(), block.getY(), block.getZ()))) {
                // Um livro no atril ou um disco na jukebox é decoração, como o que está em uma moldura.
                if (state instanceof BlockInventoryHolder holder && !(state instanceof Lectern) && !(state instanceof Jukebox)) {
                    // Cada metade de um baú duplo entra por conta própria, porque a outra pode estar fora do lugar.
                    found.add(new Container(state.getLocation(),
                            state instanceof Chest chest ? chest.getBlockInventory() : holder.getInventory()));
                }
            }
            for (Entity entity : chunk.getEntities()) {
                Location at = entity.getLocation();
                if ((entity instanceof StorageMinecart || entity instanceof HopperMinecart || entity instanceof ChestBoat)
                        && box.contains(at.getBlockX(), at.getBlockY(), at.getBlockZ())) {
                    found.add(new Container(at, ((InventoryHolder) entity).getInventory()));
                }
            }
            return found;
        });
    }
}
