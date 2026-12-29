package br.com.terralix.platform;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Boat;
import org.bukkit.entity.CopperGolem;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerSignOpenEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.jspecify.annotations.Nullable;

/** Tudo com a API do Spigot. A do Paper herda daqui o que não precisa mudar. */
public class SpigotPlatform implements Platform {

    private static final int MILLIS_PER_TICK = 50;
    /** O jogo recusa um livro com título maior. */
    private static final int BOOK_TITLE = 32;
    /** Vem antes de cada item guardado por aqui, para não ser confundido com o formato do Paper. */
    private static final byte[] MARK = "TXS1".getBytes(StandardCharsets.US_ASCII);

    private final KnownPlayers known = new KnownPlayers(Path.of("usercache.json"));
    private @Nullable Origins origins;
    private int tick;

    @Override
    public String name() {
        return "Spigot";
    }

    @Override
    public void start(Plugin plugin) {
        origins = new Origins(plugin);
        plugin.getServer().getPluginManager().registerEvents(origins, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tick++, 1, 1);
    }

    // Textos

    @Override
    public void send(CommandSender receiver, Component text) {
        receiver.spigot().sendMessage(SpigotText.bungee(text));
    }

    @Override
    public void actionBar(Player player, Component text) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, SpigotText.bungee(text));
    }

    @Override
    public void title(Player player, Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        player.sendTitle(SpigotText.section(title), SpigotText.section(subtitle), ticks(fadeIn), ticks(stay), ticks(fadeOut));
    }

    private static int ticks(Duration time) {
        return (int) (time.toMillis() / MILLIS_PER_TICK);
    }

    @Override
    public void deny(AsyncPlayerPreLoginEvent event, Component reason) {
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, SpigotText.section(reason));
    }

    @Override
    public Inventory inventory(InventoryHolder holder, int size, Component title) {
        return Bukkit.createInventory(holder, size, SpigotText.section(title));
    }

    @Override
    public void describe(ItemMeta item, Component name, List<Component> lore) {
        item.setDisplayName(SpigotText.section(name));
        item.setLore(lore.stream().map(SpigotText::section).toList());
    }

    @Override
    public List<String> lore(ItemMeta item) {
        List<String> lines = item.getLore();
        return lines == null ? List.of() : lines.stream().map(ChatColor::stripColor).toList();
    }

    @Override
    public void write(BookMeta book, Component title, Component author, List<Component> pages) {
        String name = SpigotText.plain(title);
        book.setTitle(name.substring(0, Math.min(name.length(), BOOK_TITLE)));
        book.setAuthor(SpigotText.plain(author));
        pages.forEach(page -> book.spigot().addPage(new BaseComponent[] {SpigotText.bungee(page)}));
    }

    @Override
    public void openBook(Player player, ItemStack book) {
        player.openBook(book);
    }

    @Override
    public List<String> lines(SignChangeEvent event) {
        return Arrays.stream(event.getLines()).map(line -> line == null ? "" : ChatColor.stripColor(line)).toList();
    }

    @Override
    public boolean write(SignSide side, List<Component> lines) {
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = SpigotText.section(lines.get(i));
            // O jogo guarda as cores do jeito dele, então a comparação é só do texto.
            if (!ChatColor.stripColor(side.getLine(i)).equals(ChatColor.stripColor(line))) {
                side.setLine(i, line);
                changed = true;
            }
        }
        return changed;
    }

    // Itens

    @Override
    public byte[] save(ItemStack item) {
        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        saved.writeBytes(MARK);
        try (BukkitObjectOutputStream output = new BukkitObjectOutputStream(saved)) {
            output.writeObject(item);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return saved.toByteArray();
    }

    @Override
    public ItemStack read(byte[] saved) {
        if (!savedHere(saved)) {
            throw new IllegalArgumentException("o item foi guardado quando o servidor era Paper, e o Spigot não lê esse formato");
        }
        try (BukkitObjectInputStream input = new BukkitObjectInputStream(new ByteArrayInputStream(saved, MARK.length, saved.length - MARK.length))) {
            return (ItemStack) input.readObject();
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            throw new IllegalArgumentException("o item guardado está ilegível", e);
        }
    }

    /** Se o item foi guardado por esta classe, e não pelo formato do Paper. */
    protected static boolean savedHere(byte[] saved) {
        return Arrays.mismatch(saved, MARK) == MARK.length;
    }

    @Override
    public @Nullable InventoryHolder holder(Inventory inventory) {
        return inventory.getHolder();
    }

    // Mundo

    @Override
    public CompletableFuture<Chunk> load(World world, int x, int z, boolean urgent) {
        return CompletableFuture.completedFuture(world.getChunkAt(x, z));
    }

    @Override
    public CompletableFuture<Boolean> teleport(Player player, Location destination) {
        return CompletableFuture.completedFuture(player.teleport(destination, TeleportCause.COMMAND));
    }

    @Override
    public boolean collides(World world, BoundingBox box) {
        // Uma cerca ocupa um bloco e meio de altura, então o bloco de baixo também conta.
        for (int x = (int) Math.floor(box.getMinX()); x < box.getMaxX(); x++) {
            for (int y = (int) Math.floor(box.getMinY()) - 1; y < box.getMaxY(); y++) {
                for (int z = (int) Math.floor(box.getMinZ()); z < box.getMaxZ(); z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (!block.isPassable() && block.getCollisionShape().overlaps(box.clone().shift(-x, -y, -z))) {
                        return true;
                    }
                }
            }
        }
        return !world.getNearbyEntities(box, entity -> entity instanceof Boat || entity instanceof Shulker).isEmpty();
    }

    @Override
    public Collection<BlockState> tiles(Chunk chunk, Predicate<Block> filter) {
        return Arrays.stream(chunk.getTileEntities()).filter(state -> filter.test(state.getBlock())).toList();
    }

    @Override
    public @Nullable Location origin(Entity entity) {
        return origins == null ? null : origins.of(entity);
    }

    @Override
    public int tick() {
        return tick;
    }

    // Jogadores

    @Override
    public @Nullable OfflinePlayer known(String name) {
        UUID id = known.find(name);
        return id == null ? null : Bukkit.getOfflinePlayer(id);
    }

    @Override
    public long lastSeen(OfflinePlayer player) {
        return player.getLastPlayed();
    }

    // Eventos

    @Override
    public void onChat(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, String> handler) {
        listen(plugin, listener, priority, AsyncPlayerChatEvent.class, event -> {
            if (handler.test(event.getPlayer(), ChatColor.stripColor(event.getMessage()))) {
                event.setCancelled(true);
            }
        });
    }

    @Override
    public void onEditSign(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, Location> denied) {
        listen(plugin, listener, priority, PlayerSignOpenEvent.class, event -> {
            // Ao colocar a placa, a permissão já foi verificada.
            if (event.getCause() != PlayerSignOpenEvent.Cause.PLACE
                    && denied.test(event.getPlayer(), event.getSign().getLocation())) {
                event.setCancelled(true);
            }
        });
    }

    @Override
    public boolean onGolemTransport(Plugin plugin, Listener listener, EventPriority priority,
                                    BiPredicate<CopperGolem, Location> denied) {
        return false;
    }

    /** Ouve um evento que só existe nesta plataforma. */
    protected static <E extends Event> void listen(Plugin plugin, Listener listener, EventPriority priority, Class<E> type,
                                                   java.util.function.Consumer<E> handler) {
        plugin.getServer().getPluginManager().registerEvent(type, listener, priority, (ignored, event) -> {
            // Quem ouve um evento também recebe os que herdam dele.
            if (type.isInstance(event)) {
                handler.accept(type.cast(event));
            }
        }, plugin, true);
    }

    // Comandos

    @Override
    public void registerCommands(Plugin plugin, Supplier<List<RootCommand>> commands) {
        CommandMap map;
        try {
            // Não está na API, mas todo servidor feito a partir do CraftBukkit tem este método público.
            map = (CommandMap) plugin.getServer().getClass().getMethod("getCommandMap").invoke(plugin.getServer());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Este servidor não deixa registrar comandos", e);
        }
        commands.get().forEach(command -> map.register(plugin.getName().toLowerCase(java.util.Locale.ROOT),
                new SpigotCommand(plugin, command)));
    }
}
