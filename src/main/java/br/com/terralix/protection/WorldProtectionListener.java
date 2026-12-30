package br.com.terralix.protection;

import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.Actors;
import br.com.terralix.utils.Materials;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Explosive;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Protege terrenos de mudanças que não vêm direto da mão de um jogador: explosões, fogo,
 * líquidos, pistões, funis, dispensers e criaturas.
 */
final class WorldProtectionListener implements Listener {

    private static final Set<Material> TRAMPLED = Materials.matching("FARMLAND|SOIL|TURTLE_EGG");

    private final ClaimGuard guard;
    private final Supplier<Settings> settings;

    WorldProtectionListener(ClaimGuard guard, Supplier<Settings> settings) {
        this.guard = guard;
        this.settings = settings;
    }

    private Settings.Protection config() {
        return settings.get().protection();
    }

    // Explosões: o estouro acontece, mas os blocos dos terrenos ficam.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityExplode(EntityExplodeEvent event) {
        Entity entity = event.getEntity();
        Player player = Actors.responsible(entity);
        // Uma explosão liberada pelo dono só vale se vier de dentro ou de alguém que pode quebrar ali.
        event.blockList().removeIf(block -> !guard.allows(block, ClaimFlag.EXPLOSIONS)
                || (player != null ? guard.deniesQuietly(player, block.getLocation(), ClaimAction.BREAK)
                        : entity instanceof Explosive && guard.invades(origin(entity), block.getLocation())));
    }

    private static Location origin(Entity entity) {
        Location origin = Platform.current().origin(entity);
        return origin == null ? entity.getLocation() : origin;
    }

    // Fogo: dentro de um terreno, só acende o que alguém autorizado acender, e não se espalha.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onIgnite(BlockIgniteEvent event) {
        Player player = event.getPlayer() != null ? event.getPlayer() : Actors.responsible(event.getIgnitingEntity());
        if (player != null) {
            if (guard.denies(player, event.getBlock(), ClaimAction.BUILD)) {
                event.setCancelled(true);
            }
        } else if (event.getCause() != BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL
                && !guard.allows(event.getBlock(), ClaimFlag.FIRE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBurn(BlockBurnEvent event) {
        if (!guard.allows(event.getBlock(), ClaimFlag.FIRE)) {
            event.setCancelled(true);
        }
    }

    // Mudanças que atravessam a divisa.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFlow(BlockFromToEvent event) {
        if (config().liquids() && guard.invades(event.getBlock(), event.getToBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSpread(BlockSpreadEvent event) {
        if (guard.invades(event.getSource(), event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onGrow(StructureGrowEvent event) {
        Location origin = event.getLocation();
        event.getBlocks().removeIf(state -> guard.invades(origin, state.getLocation()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPistonExtend(BlockPistonExtendEvent event) {
        BlockFace direction = event.getDirection();
        // A cabeça do pistão ocupa um bloco mesmo quando não empurra nada.
        if (config().pistons() && (guard.invades(event.getBlock(), event.getBlock().getRelative(direction))
                || movesIntoClaim(event.getBlock(), event.getBlocks(), direction))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPistonRetract(BlockPistonRetractEvent event) {
        if (config().pistons() && Platform.current().facing(event.getBlock()) instanceof BlockFace head
                && movesIntoClaim(event.getBlock(), event.getBlocks(), head.getOppositeFace())) {
            event.setCancelled(true);
        }
    }

    private boolean movesIntoClaim(Block piston, List<Block> moved, BlockFace direction) {
        for (Block block : moved) {
            if (guard.invades(piston, block) || guard.invades(piston, block.getRelative(direction))) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDispense(BlockDispenseEvent event) {
        if (config().dispensers() && Platform.current().facing(event.getBlock()) instanceof BlockFace mouth
                && guard.invades(event.getBlock(), event.getBlock().getRelative(mouth))) {
            event.setCancelled(true);
        }
    }

    /** Bloqueia nos dois sentidos: tirar itens de um terreno e empurrar itens para dentro dele. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHopper(InventoryMoveItemEvent event) {
        if (!config().hoppers()) {
            return;
        }
        Location source = Platform.current().location(event.getSource());
        Location destination = Platform.current().location(event.getDestination());
        if (source != null && destination != null
                && (guard.invades(source, destination) || guard.invades(destination, source))) {
            event.setCancelled(true);
        }
    }

    // Entidades que mudam blocos.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityChangeBlock(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        Block block = event.getBlock();
        if (entity instanceof FallingBlock) {
            Location origin = Platform.current().origin(entity);
            if (origin != null && guard.invades(origin, block.getLocation())) {
                event.setCancelled(true);
            }
            return;
        }
        Player player = Actors.responsible(entity);
        if (player != null) {
            if (guard.denies(player, block, ClaimAction.BREAK)) {
                event.setCancelled(true);
            }
        } else if (Actors.isEnemy(entity) && !guard.allows(block, ClaimFlag.MOB_DAMAGE)) {
            event.setCancelled(true);
        }
    }

    /** Montarias, flechas e criaturas sobre plantações, placas de pressão e botões. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityInteract(EntityInteractEvent event) {
        Block block = event.getBlock();
        Player player = Actors.responsible(event.getEntity());
        if (player != null) {
            if (guard.deniesQuietly(player, block.getLocation(), ClaimAction.REDSTONE)) {
                event.setCancelled(true);
            }
        } else if (TRAMPLED.contains(block.getType())
                && !guard.allows(block, ClaimFlag.MOB_DAMAGE)) {
            event.setCancelled(true);
        }
    }
}
