package br.com.terralix.protection;

import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.utils.Actors;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Materials;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.NPC;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.jspecify.annotations.Nullable;

/** Faz valer as regras que o dono escolhe e que não têm a ver com a proteção de blocos. */
final class ClaimFlagListener implements Listener {

    /** Só o que aparece sem ninguém pedir: ovos, geradores e criações continuam funcionando. */
    private static final Set<String> UNPROVOKED = Set.of("NATURAL", "JOCKEY", "MOUNT", "REINFORCEMENTS", "PATROL", "RAID",
            "VILLAGE_INVASION", "NETHER_PORTAL", "TRAP", "LIGHTNING");
    private static final Set<Material> FROZEN = Materials.matching("ICE|FROSTED_ICE|SNOW|SNOW_BLOCK");
    private static final Set<Material> FIRE = Materials.matching("FIRE|SOUL_FIRE");
    private static final boolean POTION_CATEGORIES = Api.has(PotionEffectType.class, "getCategory");
    /** Para as versões que não dizem quais poções fazem mal. */
    private static final Set<String> HARMFUL = Set.of("SLOW", "SLOW_DIGGING", "HARM", "CONFUSION", "BLINDNESS", "HUNGER",
            "WEAKNESS", "POISON", "WITHER", "LEVITATION", "UNLUCK", "DARKNESS");

    /** Pérola, e a fruta do coro, que tem um nome no Spigot e outro no Paper. */
    private static final Set<String> THROWN = Set.of("ENDER_PEARL", "CONSUMABLE_EFFECT", "CHORUS_FRUIT");

    private final ClaimGuard guard;

    ClaimFlagListener(ClaimGuard guard) {
        this.guard = guard;
    }

    // PvP: os dois precisam estar onde ele é permitido.

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHit(EntityDamageByEntityEvent event) {
        cancelIfPeaceful(event, event.getDamager(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCombust(EntityCombustByEntityEvent event) {
        cancelIfPeaceful(event, event.getCombuster(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSplash(PotionSplashEvent event) {
        if (isHarmful(event)) {
            event.getAffectedEntities().stream().filter(target -> isPeaceful(event.getEntity(), target))
                    .forEach(target -> event.setIntensity(target, 0));
        }
    }

    /** Uma poção de cura jogada em um amigo não é uma briga. */
    private static boolean isHarmful(PotionSplashEvent event) {
        return event.getPotion().getEffects().stream().anyMatch(effect -> isHarmful(effect.getType()));
    }

    @SuppressWarnings("deprecation")
    private static boolean isHarmful(PotionEffectType type) {
        return POTION_CATEGORIES ? type.getCategory() == PotionEffectTypeCategory.HARMFUL : HARMFUL.contains(type.getName());
    }

    private void cancelIfPeaceful(Cancellable event, Entity attacker, Entity target) {
        if (isPeaceful(attacker, target)) {
            event.setCancelled(true);
        }
    }

    boolean isPeaceful(@Nullable Entity attacker, Entity target) {
        if (!(target instanceof Player victim)) {
            return false;
        }
        Player player = Actors.responsible(attacker);
        return player != null && !player.equals(victim) && (!guard.allows(victim.getLocation(), ClaimFlag.PVP)
                || !guard.allows(player.getLocation(), ClaimFlag.PVP));
    }

    // Criaturas

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSpawn(CreatureSpawnEvent event) {
        if (!UNPROVOKED.contains(event.getSpawnReason().name()) || event.getEntity() instanceof NPC) {
            return;
        }
        ClaimFlag flag = Actors.isEnemy(event.getEntity()) ? ClaimFlag.MONSTERS : ClaimFlag.ANIMALS;
        if (!guard.allows(event.getLocation(), flag)) {
            event.setCancelled(true);
        }
    }

    // Natureza

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onGrow(BlockGrowEvent event) {
        // Neve e pedra também chegam por aqui, em eventos que estendem este.
        if (!(event instanceof BlockFormEvent)) {
            cancelIfOff(event, event.getBlock(), ClaimFlag.GROWTH);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSpread(BlockSpreadEvent event) {
        if (!FIRE.contains(event.getNewState().getType())) {
            cancelIfOff(event, event.getBlock(), ClaimFlag.GROWTH);
        }
    }

    /** Quem usa farinha de osso quer que a planta cresça. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onTree(StructureGrowEvent event) {
        if (!event.isFromBonemeal() && !guard.allows(event.getLocation(), ClaimFlag.GROWTH)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDecay(LeavesDecayEvent event) {
        cancelIfOff(event, event.getBlock(), ClaimFlag.LEAVES);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onMelt(BlockFadeEvent event) {
        if (FROZEN.contains(event.getBlock().getType())) {
            cancelIfOff(event, event.getBlock(), ClaimFlag.ICE);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFreeze(BlockFormEvent event) {
        // As botas que congelam a água são uma escolha de quem anda.
        if (FROZEN.contains(event.getNewState().getType()) && !event.getNewState().getType().name().equals("FROSTED_ICE")) {
            cancelIfOff(event, event.getBlock(), ClaimFlag.ICE);
        }
    }

    private void cancelIfOff(Cancellable event, Block block, ClaimFlag flag) {
        if (!guard.allows(block, flag)) {
            event.setCancelled(true);
        }
    }

    // Jogadores

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && event.getFoodLevel() < player.getFoodLevel()
                && !guard.allows(event.getEntity().getLocation(), ClaimFlag.HUNGER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && event.getEntity() instanceof Player
                && !guard.allows(event.getEntity().getLocation(), ClaimFlag.FALL_DAMAGE)) {
            event.setCancelled(true);
        }
    }

    /** Quem faz parte do terreno e pode abrir as portas dele chega como quiser. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPearl(PlayerTeleportEvent event) {
        boolean thrown = THROWN.contains(event.getCause().name());
        if (thrown && !guard.allows(event.getTo(), ClaimFlag.PEARLS)
                && guard.denies(event.getPlayer(), event.getTo(), ClaimAction.DOOR)) {
            event.setCancelled(true);
        }
    }
}
