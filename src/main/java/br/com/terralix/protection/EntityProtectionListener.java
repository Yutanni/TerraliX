package br.com.terralix.protection;

import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.permissions.ActionClassifier;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.utils.Actors;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerUnleashEntityEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;

/** Protege animais, aldeões, veículos e decorações. Monstros e jogadores ficam de fora. */
final class EntityProtectionListener implements Listener {

    private final ClaimGuard guard;

    EntityProtectionListener(ClaimGuard guard) {
        this.guard = guard;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onInteract(PlayerInteractEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onInteractAt(PlayerInteractAtEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onArmorStand(PlayerArmorStandManipulateEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onShear(PlayerShearEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBucketEntity(PlayerBucketEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onLeash(PlayerLeashEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onUnleash(PlayerUnleashEntityEvent event) {
        cancelIfDenied(event, event.getPlayer(), event.getEntity());
    }

    /** A vara de pesca puxa animais para fora do terreno. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_ENTITY && event.getCaught() != null) {
            cancelIfDenied(event, event.getPlayer(), event.getCaught());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlace(EntityPlaceEvent event) {
        Player player = event.getPlayer();
        if (player != null && guard.denies(player, event.getEntity().getLocation(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHang(HangingPlaceEvent event) {
        Player player = event.getPlayer();
        if (player != null && guard.denies(player, event.getEntity().getLocation(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHangingBreak(HangingBreakEvent event) {
        Player player = event instanceof HangingBreakByEntityEvent byEntity
                ? Actors.responsible(byEntity.getRemover())
                : null;
        if (player != null) {
            cancelIfDenied(event, player, event.getEntity());
        } else if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            cancelExplosion(event, event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        if (!Actors.isProtected(event.getEntity())) {
            return;
        }
        Player player = event instanceof EntityDamageByEntityEvent byEntity
                ? Actors.responsible(byEntity.getDamager())
                : null;
        if (player != null) {
            cancelIfDenied(event, player, event.getEntity());
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            cancelExplosion(event, event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCombust(EntityCombustByEntityEvent event) {
        Player player = Actors.responsible(event.getCombuster());
        if (player != null) {
            cancelIfDenied(event, player, event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSplash(PotionSplashEvent event) {
        Player player = Actors.responsible(event.getEntity());
        if (player == null) {
            return;
        }
        for (LivingEntity target : event.getAffectedEntities()) {
            if (deniesQuietly(player, target)) {
                event.setIntensity(target, 0);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onLingering(AreaEffectCloudApplyEvent event) {
        Player player = Actors.responsible(event.getEntity());
        if (player != null) {
            event.getAffectedEntities().removeIf(target -> deniesQuietly(player, target));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onVehicleDamage(VehicleDamageEvent event) {
        onVehicleAttack(event, event.getAttacker(), event.getVehicle());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onVehicleDestroy(VehicleDestroyEvent event) {
        onVehicleAttack(event, event.getAttacker(), event.getVehicle());
    }

    private void onVehicleAttack(Cancellable event, Entity attacker, Entity vehicle) {
        Player player = Actors.responsible(attacker);
        if (player != null) {
            cancelIfDenied(event, player, vehicle);
        }
    }

    /** Vale para quem entra e para quem usa um barco para carregar um animal embora. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onVehicleEnter(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player player) {
            cancelIfDenied(event, player, event.getVehicle());
            return;
        }
        Player driver = Actors.responsible(event.getVehicle());
        if (driver != null) {
            cancelIfDenied(event, driver, event.getEntered());
        }
    }

    private void cancelIfDenied(Cancellable event, Player player, Entity target) {
        if (Actors.isProtected(target) && !Actors.isOwnPet(player, target)
                && guard.denies(player, target.getLocation(), ActionClassifier.touching(target))) {
            event.setCancelled(true);
        }
    }

    private boolean deniesQuietly(Player player, Entity target) {
        return Actors.isProtected(target) && !Actors.isOwnPet(player, target)
                && guard.deniesQuietly(player, target.getLocation(), ActionClassifier.touching(target));
    }

    private void cancelExplosion(Cancellable event, Entity target) {
        if (!guard.allows(target.getLocation(), ClaimFlag.EXPLOSIONS)) {
            event.setCancelled(true);
        }
    }
}
