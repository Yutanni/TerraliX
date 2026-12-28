package br.com.terralix.protection;

import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.utils.Actors;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Explosive;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * Protege terrenos de mudanças que não vêm direto da mão de um jogador: explosões, fogo,
 * líquidos, pistões, funis, dispensers e criaturas.
 */
final class WorldProtectionListener implements Listener {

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

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> !guard.allows(block, ClaimFlag.EXPLOSIONS)
                || guard.invades(event.getBlock(), block));
    }

    private static Location origin(Entity entity) {
        Location origin = entity.getOrigin();
        return origin == null ? entity.getLocation() : origin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPrimeTnt(TNTPrimeEvent event) {
        Player player = Actors.responsible(event.getPrimingEntity());
        if (player != null && guard.denies(player, event.getBlock(), ClaimAction.BREAK)) {
            event.setCancelled(true);
        }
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
    void onFertilize(BlockFertilizeEvent event) {
        event.getBlocks().removeIf(state -> guard.invades(event.getBlock().getLocation(), state.getLocation()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSponge(SpongeAbsorbEvent event) {
        event.getBlocks().removeIf(state -> guard.invades(event.getBlock().getLocation(), state.getLocation()));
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
        if (config().pistons() && event.getBlock().getBlockData() instanceof Directional piston
                && movesIntoClaim(event.getBlock(), event.getBlocks(), piston.getFacing().getOppositeFace())) {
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
        BlockData data = event.getBlock().getBlockData();
        if (config().dispensers() && data instanceof Directional dispenser
                && guard.invades(event.getBlock(), event.getBlock().getRelative(dispenser.getFacing()))) {
            event.setCancelled(true);
        }
    }

    /** Bloqueia nos dois sentidos: tirar itens de um terreno e empurrar itens para dentro dele. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHopper(InventoryMoveItemEvent event) {
        if (!config().hoppers()) {
            return;
        }
        Location source = event.getSource().getLocation();
        Location destination = event.getDestination().getLocation();
        if (source != null && destination != null
                && (guard.invades(source, destination) || guard.invades(destination, source))) {
            event.setCancelled(true);
        }
    }

    /** Golems de cobre carregam itens de um baú para outro. */
    @EventHandler(priority = EventPriority.LOW)
    void onItemTransport(ItemTransportingEntityValidateTargetEvent event) {
        if (config().hoppers() && guard.invades(event.getEntity().getLocation(), event.getBlock().getLocation())) {
            event.setAllowed(false);
        }
    }

    // Entidades que mudam blocos.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityChangeBlock(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        Block block = event.getBlock();
        if (entity instanceof FallingBlock) {
            Location origin = entity.getOrigin();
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
        } else if ((entity instanceof Enemy || entity instanceof Boss) && !guard.allows(block, ClaimFlag.MOB_DAMAGE)) {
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
        } else if ((block.getType() == Material.FARMLAND || block.getType() == Material.TURTLE_EGG)
                && !guard.allows(block, ClaimFlag.MOB_DAMAGE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onProjectileHit(ProjectileHitEvent event) {
        Block block = event.getHitBlock();
        if (block == null || block.getType() != Material.TARGET && block.getType() != Material.BELL) {
            return;
        }
        Player player = Actors.responsible(event.getEntity());
        if (player != null && guard.denies(player, block, ClaimAction.REDSTONE)) {
            event.setCancelled(true);
        }
    }

    /** Um portal do outro lado do Nether não pode nascer dentro do terreno de alguém. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPortal(PortalCreateEvent event) {
        if (event.getReason() != PortalCreateEvent.CreateReason.NETHER_PAIR) {
            return;
        }
        Player player = Actors.responsible(event.getEntity());
        boolean blocked = event.getBlocks().stream().anyMatch(state -> player == null
                ? guard.isClaimed(state.getLocation())
                : guard.deniesQuietly(player, state.getLocation(), ClaimAction.BUILD));
        if (blocked) {
            event.setCancelled(true);
        }
    }
}
