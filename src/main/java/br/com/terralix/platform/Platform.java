package br.com.terralix.platform;

import com.mojang.brigadier.tree.LiteralCommandNode;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.CopperGolem;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.jspecify.annotations.Nullable;

/** O que o plugin pede ao servidor de um jeito diferente no Spigot e no Paper. */
public interface Platform {

    /** A do servidor em que o plugin está. */
    static Platform current() {
        return Platforms.current();
    }

    /** Como o servidor aparece nos avisos: "Paper" ou "Spigot". */
    String name();

    /** Prepara o que esta plataforma precisa acompanhar por conta própria. Chamado uma vez, ao ligar. */
    void start(Plugin plugin);

    // Textos

    void send(CommandSender receiver, Component text);

    void actionBar(Player player, Component text);

    void title(Player player, Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut);

    void deny(AsyncPlayerPreLoginEvent event, Component reason);

    Inventory inventory(InventoryHolder holder, int size, Component title);

    void describe(ItemMeta item, Component name, List<Component> lore);

    /** A descrição de um item sem cores, linha por linha; vazia se não houver. */
    List<String> lore(ItemMeta item);

    void write(BookMeta book, Component title, Component author, List<Component> pages);

    void openBook(Player player, ItemStack book);

    /** O que o jogador escreveu na placa, sem cores. */
    List<String> lines(SignChangeEvent event);

    /** @return falso se a placa já estava assim */
    boolean write(SignSide side, List<Component> lines);

    // Itens

    byte[] save(ItemStack item);

    /** @throws IllegalArgumentException se não der para ler */
    ItemStack read(byte[] saved);

    /** O dono do inventário, sem copiar o bloco quando o servidor permite. */
    @Nullable InventoryHolder holder(Inventory inventory);

    // Mundo

    /** Carrega um chunk, sem travar o servidor quando ele permite. */
    CompletableFuture<Chunk> load(World world, int x, int z, boolean urgent);

    CompletableFuture<Boolean> teleport(Player player, Location destination);

    /** Se algum bloco ou barco ocupa a caixa. */
    boolean collides(World world, BoundingBox box);

    /** Baús, placas e outros blocos com dados que passam no filtro. */
    Collection<BlockState> tiles(Chunk chunk, Predicate<Block> filter);

    /** Onde uma TNT, uma bola de fogo ou um bloco em queda surgiu; {@code null} se não se sabe. */
    @Nullable Location origin(Entity entity);

    /** Quantos ticks o servidor já rodou. Só serve para comparar um com outro. */
    int tick();

    // Jogadores

    /** Procura pelo nome alguém que já entrou, sem consultar a internet. */
    @Nullable OfflinePlayer known(String name);

    /** Quando o jogador saiu pela última vez, em milissegundos. */
    long lastSeen(OfflinePlayer player);

    // Eventos. Param junto com os outros de listener.

    /**
     * Ouve o chat, fora da thread principal.
     *
     * @param handler recebe o jogador e o texto sem cores; {@code true} esconde a mensagem de todos
     */
    void onChat(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, String> handler);

    /** @param denied diz se o jogador não pode reescrever a placa que está ali */
    void onEditSign(Plugin plugin, Listener listener, EventPriority priority, BiPredicate<Player, Location> denied);

    /**
     * @param denied diz se o golem de cobre não pode usar o baú que está ali
     * @return se o servidor avisa quando um golem escolhe um baú; sem isso, nada foi feito
     */
    boolean onGolemTransport(Plugin plugin, Listener listener, EventPriority priority,
                             BiPredicate<CopperGolem, Location> denied);

    // Comandos

    /** Um comando, com a explicação e os outros nomes dele. */
    record RootCommand(LiteralCommandNode<CommandSender> node, String description, List<String> aliases) {
    }

    /** @param commands pedido de novo sempre que o servidor remonta a lista de comandos */
    void registerCommands(Plugin plugin, Supplier<List<RootCommand>> commands);
}
