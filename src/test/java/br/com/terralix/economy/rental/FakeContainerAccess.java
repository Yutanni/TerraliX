package br.com.terralix.economy.rental;

import br.com.terralix.claims.subdivision.Subdivision;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;

/** Só conhece os baús que o teste colocou: o MockBukkit não sabe procurar em um chunk. */
public final class FakeContainerAccess implements ContainerAccess {

    private final List<Block> placed = new ArrayList<>();

    /** Coloca um baú de verdade no mundo simulado e devolve o inventário dele. */
    public Inventory place(Block block) {
        block.setType(Material.CHEST);
        placed.add(block);
        return inventory(block);
    }

    private static Inventory inventory(Block block) {
        return ((Chest) block.getState()).getBlockInventory();
    }

    @Override
    public CompletableFuture<List<Container>> containers(World world, Subdivision.Box box, int chunkX, int chunkZ) {
        return CompletableFuture.completedFuture(placed.stream()
                .filter(block -> block.getX() >> 4 == chunkX && block.getZ() >> 4 == chunkZ
                        && box.contains(block.getX(), block.getY(), block.getZ()))
                .map(block -> new Container(block.getLocation(), inventory(block))).toList());
    }
}
