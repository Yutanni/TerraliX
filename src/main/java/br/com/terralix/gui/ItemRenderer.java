package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.MenuSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Server;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** Transforma um item do menus.yml em um item do jogo. */
final class ItemRenderer {

    private static final String TEXT = "<texto>";
    private static final int LINE_LENGTH = 40;

    private final Server server;

    ItemRenderer(Server server) {
        this.server = server;
    }

    ItemStack render(MenuSettings.Item item, Look look, TagResolver placeholders) {
        ItemStack stack = ItemStack.of(look.icon() == null ? item.icon() : look.icon());
        stack.editMeta(meta -> {
            meta.displayName(text(item.name(), placeholders));
            meta.lore(item.lore().stream().flatMap(line -> lines(line, look.text(), placeholders)).toList());
            meta.addItemFlags(ItemFlag.values());
            // Sem nome nem descrição, o jogo mostraria uma caixinha vazia ao passar o mouse.
            meta.setHideTooltip(item.name().isBlank() && item.lore().isEmpty());
            if (item.glowing() || look.glowing()) {
                meta.setEnchantmentGlintOverride(true);
            }
            if (look.head() != null && meta instanceof SkullMeta skull) {
                skull.setOwningPlayer(server.getOfflinePlayer(look.head()));
            }
        });
        return stack;
    }

    private static Stream<Component> lines(String line, String text, TagResolver placeholders) {
        return line.contains(TEXT)
                ? wrap(text).stream().map(part -> text(line, TagResolver.resolver(placeholders, unparsed("texto", part))))
                : Stream.of(text(line, placeholders));
    }

    /** O jogo põe nomes e descrições em itálico, a não ser que o texto diga o contrário. */
    private static Component text(String text, TagResolver placeholders) {
        return MiniMessage.miniMessage().deserialize(text, placeholders)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.strip().split("\\s+")) {
            if (!line.isEmpty() && line.length() + word.length() >= LINE_LENGTH) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
