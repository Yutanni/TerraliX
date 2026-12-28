package br.com.terralix.teleport;

import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;

/** Todo bloco sólido ocupa o bloco inteiro, e os chunks estão sempre carregados. */
public final class FakeWorldAccess implements WorldAccess {

    @Override
    public CompletableFuture<Void> load(Location center, int radius) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public boolean collides(World world, BoundingBox box) {
        for (int x = (int) Math.floor(box.getMinX()); x < box.getMaxX(); x++) {
            for (int y = (int) Math.floor(box.getMinY()); y < box.getMaxY(); y++) {
                for (int z = (int) Math.floor(box.getMinZ()); z < box.getMaxZ(); z++) {
                    if (world.getBlockAt(x, y, z).getType().isSolid()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public CompletableFuture<Boolean> move(Player player, Location destination) {
        return CompletableFuture.completedFuture(
                player.teleport(destination, PlayerTeleportEvent.TeleportCause.COMMAND));
    }
}
