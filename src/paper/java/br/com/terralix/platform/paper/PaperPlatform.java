package br.com.terralix.platform.paper;

import br.com.terralix.platform.SpigotPlatform;
import br.com.terralix.platform.paper.text.PaperText;
import br.com.terralix.utils.Box;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.CopperGolem;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.jspecify.annotations.Nullable;

/** O que o Paper faz sozinho, sem travar o servidor ou com textos completos em todo lugar. */
public final class PaperPlatform extends SpigotPlatform {

    @Override
    public String name() {
        return "Paper";
    }

    @Override
    public void start(Plugin plugin) {
        // O Paper já conta os ticks e lembra onde cada entidade surgiu.
    }

    private static String json(Component text) {
        return GsonComponentSerializer.gson().serialize(text);
    }

    private static List<String> json(List<Component> texts) {
        return texts.stream().map(PaperPlatform::json).toList();
    }

    @Override
    public void send(CommandSender receiver, Component text) {
        PaperText.send(receiver, json(text));
    }

    @Override
    public void actionBar(Player player, Component text) {
        PaperText.actionBar(player, json(text));
    }

    @Override
    public void title(Player player, Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        PaperText.title(player, json(title), json(subtitle), fadeIn, stay, fadeOut);
    }

    @Override
    public void deny(AsyncPlayerPreLoginEvent event, Component reason) {
        PaperText.deny(event, json(reason));
    }

    @Override
    public Inventory inventory(InventoryHolder holder, int size, Component title) {
        return PaperText.inventory(holder, size, json(title));
    }

    @Override
    public void describe(ItemMeta item, Component name, List<Component> lore) {
        PaperText.describe(item, json(name), json(lore));
    }

    @Override
    public List<String> lore(ItemMeta item) {
        return PaperText.lore(item);
    }

    @Override
    public void write(BookMeta book, Component title, Component author, List<Component> pages) {
        PaperText.write(book, json(title), json(author), json(pages));
    }

    @Override
    public List<String> lines(SignChangeEvent event) {
        return PaperText.lines(event);
    }

    @Override
    public boolean write(Sign sign, List<Component> lines) {
        return PaperText.write(sign.getSide(Side.FRONT), json(lines));
    }

    @Override
    public byte[] save(ItemStack item) {
        return item.serializeAsBytes();
    }

    /** Um servidor que era Spigot tem itens guardados nos dois formatos. */
    @Override
    public ItemStack read(byte[] saved) {
        return savedHere(saved) ? super.read(saved) : ItemStack.deserializeBytes(saved);
    }

    @Override
    public @Nullable InventoryHolder holder(Inventory inventory) {
        return inventory.getHolder(false);
    }

    @Override
    public CompletableFuture<Chunk> load(World world, int x, int z, boolean urgent) {
        return urgent ? world.getChunkAtAsyncUrgently(x, z) : world.getChunkAtAsync(x, z);
    }

    @Override
    public CompletableFuture<Boolean> teleport(Player player, Location destination) {
        return player.teleportAsync(destination, TeleportCause.COMMAND);
    }

    @Override
    public boolean collides(World world, Box box) {
        return world.hasCollisionsIn(new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
    }

    @Override
    public Collection<BlockState> tiles(Chunk chunk, Predicate<Block> filter) {
        return chunk.getTileEntities(filter, false);
    }

    @Override
    public @Nullable Location origin(Entity entity) {
        return entity.getOrigin();
    }

    @Override
    public int tick() {
        return Bukkit.getCurrentTick();
    }

    @Override
    public @Nullable OfflinePlayer known(String name) {
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    @Override
    public long lastSeen(OfflinePlayer player) {
        return player.getLastSeen();
    }

    @Override
    public void onChat(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, String> handler) {
        listen(plugin, listener, priority, AsyncChatEvent.class, event -> {
            if (handler.test(event.getPlayer(), PaperText.message(event))) {
                event.setCancelled(true);
            }
        });
    }

    @Override
    public void onEditSign(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, Location> denied) {
        listen(plugin, listener, priority, PlayerOpenSignEvent.class, event -> {
            // Ao colocar a placa, a permissão já foi verificada.
            if (event.getCause() != PlayerOpenSignEvent.Cause.PLACE
                    && denied.test(event.getPlayer(), event.getSign().getLocation())) {
                event.setCancelled(true);
            }
        });
    }

    @Override
    public boolean onGolemTransport(Plugin plugin, Listener listener, EventPriority priority,
                                    BiPredicate<CopperGolem, Location> denied) {
        listen(plugin, listener, priority, ItemTransportingEntityValidateTargetEvent.class, event -> {
            if (event.getEntity() instanceof CopperGolem golem && denied.test(golem, event.getBlock().getLocation())) {
                event.setAllowed(false);
            }
        });
        return true;
    }

    @Override
    public void registerCommands(Plugin plugin, Supplier<List<RootCommand>> commands) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> commands.get().forEach(command ->
                event.registrar().register(PaperCommands.convert(command.node()), command.description(), command.aliases())));
    }
}
