package br.com.terralix.protection;

import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.utils.Actors;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Materials;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.plugin.Plugin;

/**
 * A proteção nos eventos que chegaram ou mudaram depois da 1.8. Eles são registrados um a um porque, com a anotação
 * de sempre, um evento que falta faz o servidor recusar a classe inteira.
 */
final class NewerEventsListener implements Listener {

    private static final Set<Material> TARGETS = Materials.matching("TARGET|BELL");
    /** O portal que o jogo faz do outro lado, no nome de hoje e no de antes da 1.14. */
    private static final Set<String> ARRIVALS = Set.of("NETHER_PAIR", "OBC_DESTINATION");

    private final Plugin plugin;
    private final ClaimGuard guard;
    private final EntityProtectionListener entities;
    private final ClaimFlagListener flags;

    NewerEventsListener(Plugin plugin, ClaimGuard guard, EntityProtectionListener entities, ClaimFlagListener flags) {
        this.plugin = plugin;
        this.guard = guard;
        this.entities = entities;
        this.flags = flags;
    }

    void start() {
        on("block.BlockExplodeEvent", event -> onExplode((BlockExplodeEvent) event));
        on("block.TNTPrimeEvent", event -> onPrimeTnt((TNTPrimeEvent) event));
        on("block.BlockFertilizeEvent", event -> onFertilize((BlockFertilizeEvent) event));
        on("block.SpongeAbsorbEvent", event -> onSponge((SpongeAbsorbEvent) event));
        on("entity.AreaEffectCloudApplyEvent", event -> onLingering((AreaEffectCloudApplyEvent) event));
        on("entity.EntityPlaceEvent", event -> onPlace((EntityPlaceEvent) event));
        on("entity.ProjectileHitEvent", event -> onProjectileHit((ProjectileHitEvent) event));
        on("player.PlayerBucketEntityEvent", event -> onBucketEntity((PlayerBucketEntityEvent) event));
        on("player.PlayerHarvestBlockEvent", event -> onHarvest((PlayerHarvestBlockEvent) event));
        on("player.PlayerTakeLecternBookEvent", event -> onTakeBook((PlayerTakeLecternBookEvent) event));
        on("world.PortalCreateEvent", event -> onPortal((PortalCreateEvent) event));
    }

    private void on(String name, Consumer<Event> handler) {
        Class<? extends Event> type;
        try {
            type = Class.forName("org.bukkit.event." + name).asSubclass(Event.class);
        } catch (ClassNotFoundException e) {
            return;
        }
        // Um evento que ainda não dava para cancelar não serve para proteger.
        if (Cancellable.class.isAssignableFrom(type)) {
            plugin.getServer().getPluginManager().registerEvent(type, this, EventPriority.LOW, (ignored, event) -> {
                if (type.isInstance(event)) {
                    handler.accept(event);
                }
            }, plugin, true);
        }
    }

    /** O estouro acontece, mas os blocos dos terrenos ficam. */
    private void onExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> !guard.allows(block, ClaimFlag.EXPLOSIONS)
                || guard.invades(event.getBlock(), block));
    }

    private void onPrimeTnt(TNTPrimeEvent event) {
        Player player = Actors.responsible(event.getPrimingEntity());
        if (player != null && guard.denies(player, event.getBlock(), ClaimAction.BREAK)) {
            event.setCancelled(true);
        }
    }

    private void onFertilize(BlockFertilizeEvent event) {
        keepOutside(event.getBlock(), event.getBlocks());
    }

    private void onSponge(SpongeAbsorbEvent event) {
        keepOutside(event.getBlock(), event.getBlocks());
    }

    private void keepOutside(Block source, List<BlockState> changed) {
        changed.removeIf(state -> guard.invades(source.getLocation(), state.getLocation()));
    }

    private void onLingering(AreaEffectCloudApplyEvent event) {
        Player player = Actors.responsible(event.getEntity());
        event.getAffectedEntities().removeIf(target -> player != null && entities.deniesQuietly(player, target)
                || flags.isPeaceful(event.getEntity(), target));
    }

    private void onPlace(EntityPlaceEvent event) {
        Player player = event.getPlayer();
        if (player != null && guard.denies(player, event.getEntity().getLocation(), ClaimAction.BUILD)) {
            event.setCancelled(true);
        }
    }

    private void onProjectileHit(ProjectileHitEvent event) {
        Block block = event.getHitBlock();
        if (block == null || !TARGETS.contains(block.getType())) {
            return;
        }
        Player player = Actors.responsible(event.getEntity());
        if (player != null && guard.denies(player, block, ClaimAction.REDSTONE)) {
            event.setCancelled(true);
        }
    }

    private void onBucketEntity(PlayerBucketEntityEvent event) {
        entities.cancelIfDenied(event, event.getPlayer(), event.getEntity());
    }

    private void onHarvest(PlayerHarvestBlockEvent event) {
        if (guard.denies(event.getPlayer(), event.getHarvestedBlock(), ClaimAction.HARVEST)) {
            event.setCancelled(true);
        }
    }

    private void onTakeBook(PlayerTakeLecternBookEvent event) {
        if (guard.denies(event.getPlayer(), event.getLectern().getLocation(), ClaimAction.CONTAINER)) {
            event.setCancelled(true);
        }
    }

    /** Um portal do outro lado do Nether não pode nascer dentro do terreno de alguém. */
    private void onPortal(PortalCreateEvent event) {
        if (!ARRIVALS.contains(event.getReason().name())) {
            return;
        }
        Player player = Api.has(PortalCreateEvent.class, "getEntity") ? Actors.responsible(event.getEntity()) : null;
        for (Object part : blocks(event)) {
            Location at = part instanceof BlockState state ? state.getLocation() : ((Block) part).getLocation();
            if (player == null ? guard.isClaimed(at) : guard.deniesQuietly(player, at, ClaimAction.BUILD)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** Até a 1.13, este método devolvia outro tipo de lista, e chamá-lo direto dá erro. */
    private static Collection<?> blocks(PortalCreateEvent event) {
        try {
            Method method = PortalCreateEvent.class.getMethod("getBlocks");
            return (Collection<?>) method.invoke(event);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
