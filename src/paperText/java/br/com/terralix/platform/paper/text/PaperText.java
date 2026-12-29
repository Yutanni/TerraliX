package br.com.terralix.platform.paper.text;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.block.sign.SignSide;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Os textos completos do Paper. No jar, o resto do plugin usa uma cópia própria do Adventure, com outro
 * nome de pacote, para não se misturar com a de outros plugins no Spigot. Só esta classe usa a do Paper,
 * então os textos chegam aqui em JSON.
 */
public final class PaperText {

    private PaperText() {
    }

    private static Component read(String json) {
        return GsonComponentSerializer.gson().deserialize(json);
    }

    private static List<Component> read(List<String> json) {
        return json.stream().map(PaperText::read).toList();
    }

    private static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    public static void send(CommandSender receiver, String text) {
        receiver.sendMessage(read(text));
    }

    public static void actionBar(Player player, String text) {
        player.sendActionBar(read(text));
    }

    public static void title(Player player, String title, String subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        player.showTitle(Title.title(read(title), read(subtitle), Title.Times.times(fadeIn, stay, fadeOut)));
    }

    public static void deny(AsyncPlayerPreLoginEvent event, String reason) {
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, read(reason));
    }

    public static Inventory inventory(InventoryHolder holder, int size, String title) {
        return Bukkit.createInventory(holder, size, read(title));
    }

    public static void describe(ItemMeta item, String name, List<String> lore) {
        item.displayName(read(name));
        item.lore(read(lore));
    }

    /** A descrição, sem cores. */
    public static List<String> lore(ItemMeta item) {
        List<Component> lines = item.lore();
        return lines == null ? List.of() : lines.stream().map(PaperText::plain).toList();
    }

    public static void write(BookMeta book, String title, String author, List<String> pages) {
        book.title(read(title));
        book.author(read(author));
        book.addPages(read(pages).toArray(Component[]::new));
    }

    /** As linhas que o jogador escreveu, sem cores. */
    public static List<String> lines(SignChangeEvent event) {
        return event.lines().stream().map(PaperText::plain).toList();
    }

    /** @return se algo mudou */
    public static boolean write(SignSide side, List<String> json) {
        List<Component> lines = read(json);
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            changed |= !side.line(i).equals(lines.get(i));
            side.line(i, lines.get(i));
        }
        return changed;
    }

    /** A mensagem, sem cores. */
    public static String message(AsyncChatEvent event) {
        return plain(event.message());
    }
}
