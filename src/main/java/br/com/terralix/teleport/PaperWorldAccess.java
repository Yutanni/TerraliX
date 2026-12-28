package br.com.terralix.teleport;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.BoundingBox;

/** Usa os métodos assíncronos do Paper. */
public final class PaperWorldAccess implements WorldAccess {

    @Override
    public CompletableFuture<Void> load(Location center, int radius) {
        World world = center.getWorld();
        List<CompletableFuture<?>> chunks = new ArrayList<>();
        for (int x = (center.getBlockX() - radius) >> 4; x <= (center.getBlockX() + radius) >> 4; x++) {
            for (int z = (center.getBlockZ() - radius) >> 4; z <= (center.getBlockZ() + radius) >> 4; z++) {
                chunks.add(world.getChunkAtAsyncUrgently(x, z));
            }
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new));
    }

    @Override
    public boolean collides(World world, BoundingBox box) {
        return world.hasCollisionsIn(box);
    }

    @Override
    public CompletableFuture<Boolean> move(Player player, Location destination) {
        // Quem carrega outro jogador não é teleportado pelo servidor.
        player.eject();
        return player.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.COMMAND);
    }
}
