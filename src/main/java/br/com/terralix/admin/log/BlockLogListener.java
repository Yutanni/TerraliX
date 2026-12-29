package br.com.terralix.admin.log;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.Actors;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.jspecify.annotations.Nullable;

/** Registra o que muda dentro dos terrenos, depois que os outros plugins já decidiram se podia. */
final class BlockLogListener implements Listener {

    private static final String AIR = "minecraft:air";
    private static final Duration NEXT_TICK = Duration.ofMillis(50);

    private final Context context;
    private final BlockLog log;

    BlockLogListener(Context context, BlockLog log) {
        this.context = context;
        this.log = log;
    }

    private void record(Location where, @Nullable Player player, LogKind kind, @Nullable String before,
                        @Nullable String after, @Nullable String details) {
        Claim claim = context.claims().at(where);
        if (claim != null) {
            log.record(new BlockLog.Change(claim.id(), player == null ? null : player.getUniqueId(), kind,
                    AuditLog.Position.of(where), before, after, details, System.currentTimeMillis()));
        }
    }

    private static String data(Block block) {
        return block.getBlockData().getAsString();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        record(block.getLocation(), event.getPlayer(), LogKind.BREAK, data(block), AIR, null);
        // A outra metade de uma porta ou cama cai junto, sem um evento só dela.
        otherHalf(block).ifPresent(other ->
                record(other.getLocation(), event.getPlayer(), LogKind.BREAK, data(other), AIR, null));
    }

    private static Optional<Block> otherHalf(Block block) {
        BlockFace side = switch (block.getBlockData()) {
            case Stairs ignored -> null;
            case TrapDoor ignored -> null;
            case Bisected half -> half.getHalf() == Bisected.Half.BOTTOM ? BlockFace.UP : BlockFace.DOWN;
            case Bed bed -> bed.getPart() == Bed.Part.FOOT ? bed.getFacing() : bed.getFacing().getOppositeFace();
            default -> null;
        };
        return Optional.ofNullable(side).map(block::getRelative).filter(other -> other.getType() == block.getType());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onPlace(BlockPlaceEvent event) {
        List<BlockState> replaced = event instanceof BlockMultiPlaceEvent multiple
                ? multiple.getReplacedBlockStates() : List.of(event.getBlockReplacedState());
        for (BlockState state : replaced) {
            record(state.getLocation(), event.getPlayer(), LogKind.PLACE, state.getBlockData().getAsString(),
                    data(state.getBlock()), null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onBucketEmpty(PlayerBucketEmptyEvent event) {
        afterwards(event.getBlock(), event.getPlayer(), "balde");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onBucketFill(PlayerBucketFillEvent event) {
        afterwards(event.getBlock(), event.getPlayer(), "balde");
    }

    /** O evento acontece antes da mudança, então o resultado só pode ser lido no tick seguinte. */
    private void afterwards(Block block, @Nullable Player player, String details) {
        if (context.claims().at(block) == null) {
            return;
        }
        String before = data(block);
        context.tasks().later(NEXT_TICK, () -> {
            String after = data(block);
            if (!after.equals(before)) {
                record(block.getLocation(), player, LogKind.CHANGE, before, after, details);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onBurn(BlockBurnEvent event) {
        record(event.getBlock().getLocation(), null, LogKind.CHANGE, data(event.getBlock()), AIR, "fogo");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onExplode(EntityExplodeEvent event) {
        Player player = Actors.responsible(event.getEntity());
        event.blockList().forEach(block -> record(block.getLocation(), player, LogKind.CHANGE, data(block), AIR, "explosao"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onExplode(BlockExplodeEvent event) {
        event.blockList().forEach(block -> record(block.getLocation(), null, LogKind.CHANGE, data(block), AIR, "explosao"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onEntityChange(EntityChangeBlockEvent event) {
        record(event.getBlock().getLocation(), Actors.responsible(event.getEntity()), LogKind.CHANGE,
                data(event.getBlock()), event.getBlockData().getAsString(),
                event.getEntityType().name().toLowerCase(Locale.ROOT));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onOpen(InventoryOpenEvent event) {
        Location where = event.getInventory().getLocation();
        if (where != null && event.getPlayer() instanceof Player player && context.settings().get().logs().containers()
                && !(Platform.current().holder(event.getInventory()) instanceof Player)) {
            record(where, player, LogKind.CONTAINER, null, null, where.getBlock().getType().name().toLowerCase(Locale.ROOT));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null && Actors.isProtected(event.getEntity())) {
            record(event.getEntity().getLocation(), killer, LogKind.KILL, null, null,
                    event.getEntityType().name().toLowerCase(Locale.ROOT));
        }
    }
}
