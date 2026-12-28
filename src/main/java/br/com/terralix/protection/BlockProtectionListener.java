package br.com.terralix.protection;

import br.com.terralix.permissions.ActionClassifier;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.utils.Actors;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Impede que jogadores mexam em blocos de terrenos alheios. */
final class BlockProtectionListener implements Listener {

    private final ClaimGuard guard;

    BlockProtectionListener(ClaimGuard guard) {
        this.guard = guard;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (guard.denies(event.getPlayer(), block, ActionClassifier.breaking(block.getType()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (guard.denies(player, event.getBlock(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        } else if (event instanceof BlockMultiPlaceEvent multiple) {
            // Uma cama ou porta pode começar fora do terreno e terminar dentro.
            for (BlockState replaced : multiple.getReplacedBlockStates()) {
                if (!replaced.getLocation().equals(event.getBlock().getLocation())
                        && guard.denies(player, replaced.getLocation(), ClaimAction.BUILD)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBucketEmpty(PlayerBucketEmptyEvent event) {
        onBucket(event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBucketFill(PlayerBucketFillEvent event) {
        onBucket(event);
    }

    private void onBucket(PlayerBucketEvent event) {
        ClaimAction action = event instanceof PlayerBucketFillEvent ? ClaimAction.BREAK : ClaimAction.BUILD;
        if (guard.denies(event.getPlayer(), event.getBlock(), action)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onOpenSign(PlayerOpenSignEvent event) {
        // Ao colocar a placa, a permissão já foi verificada.
        if (event.getCause() != PlayerOpenSignEvent.Cause.PLACE
                && guard.denies(event.getPlayer(), event.getSign().getLocation(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSignChange(SignChangeEvent event) {
        if (guard.denies(event.getPlayer(), event.getBlock(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHarvest(PlayerHarvestBlockEvent event) {
        if (guard.denies(event.getPlayer(), event.getHarvestedBlock(), ClaimAction.HARVEST)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onTakeBook(PlayerTakeLecternBookEvent event) {
        if (guard.denies(event.getPlayer(), event.getLectern().getLocation(), ClaimAction.CONTAINER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        switch (event.getAction()) {
            case PHYSICAL -> onStep(event, block);
            case LEFT_CLICK_BLOCK -> onLeftClick(event, block);
            case RIGHT_CLICK_BLOCK -> onRightClick(event, block);
            default -> {
            }
        }
    }

    /** Placas de pressão, fios e plantações pisadas. */
    private void onStep(PlayerInteractEvent event, Block block) {
        ClaimAction action = ActionClassifier.clicking(block.getType()).orElse(ClaimAction.BREAK);
        if (guard.deniesQuietly(event.getPlayer(), block.getLocation(), action)) {
            event.setCancelled(true);
        }
    }

    /** Quebrar é tratado em {@link #onBreak}; aqui ficam os blocos que reagem ao toque. */
    private void onLeftClick(PlayerInteractEvent event, Block block) {
        if ((block.getType() == Material.DRAGON_EGG || block.getType() == Material.NOTE_BLOCK)
                && guard.denies(event.getPlayer(), block, ClaimAction.MECHANISM)) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    private void onRightClick(PlayerInteractEvent event, Block block) {
        Player player = event.getPlayer();
        if (!ActionClassifier.isPersonal(block.getType())) {
            // Blocos desconhecidos também são negados, só que sem aviso: uma versão nova do jogo
            // pode trazer um bloco que esta lista ainda não conhece.
            Optional<ClaimAction> action = ActionClassifier.clicking(block.getType());
            boolean denied = action.isPresent()
                    ? guard.denies(player, block, action.get())
                    : guard.deniesQuietly(player, block.getLocation(), ClaimAction.MECHANISM);
            if (denied) {
                event.setUseInteractedBlock(Event.Result.DENY);
            }
        }
        ItemStack item = event.getItem();
        if (item != null && ActionClassifier.affectsWorld(item)) {
            Block beside = block.getRelative(event.getBlockFace());
            if (guard.denies(player, block, ClaimAction.BUILD) || guard.denies(player, beside, ClaimAction.BUILD)) {
                event.setUseItemInHand(Event.Result.DENY);
            }
        }
    }

    /** Cobre o que o clique não vê, como a metade de um baú duplo que fica dentro do terreno. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onOpenInventory(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        InventoryHolder holder = event.getInventory().getHolder(false);
        if (holder instanceof Player || holder instanceof Entity entity && Actors.isOwnPet(player, entity)) {
            return;
        }
        if (holder instanceof DoubleChest chest) {
            if (deniesSide(player, chest.getLeftSide(false)) || deniesSide(player, chest.getRightSide(false))) {
                event.setCancelled(true);
            }
            return;
        }
        Location location = event.getInventory().getLocation();
        if (location != null && !ActionClassifier.isPersonal(location.getBlock().getType())
                && guard.deniesQuietly(player, location, ClaimAction.CONTAINER)) {
            event.setCancelled(true);
        }
    }

    private boolean deniesSide(Player player, InventoryHolder side) {
        Location location = side == null ? null : side.getInventory().getLocation();
        return location != null && guard.deniesQuietly(player, location, ClaimAction.CONTAINER);
    }
}
