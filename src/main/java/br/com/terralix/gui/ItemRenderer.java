package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.MenuSettings;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Items;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/** Transforma um item do menus.yml em um item do jogo. */
final class ItemRenderer {

    private static final String TEXT = "<texto>";
    private static final int LINE_LENGTH = 40;

    /**
     * O que o jogo acrescenta ao item, como dano e atributos, e que não interessa em um menu. No Spigot a lista também
     * traz a nossa descrição e o nosso nome. No Paper esses dois não existem, por isso a comparação é pelo nome.
     */
    private static final ItemFlag[] EXTRAS = Arrays.stream(ItemFlag.values())
            .filter(flag -> !Set.of("HIDE_LORE", "HIDE_CUSTOM_NAME").contains(flag.name()))
            .toArray(ItemFlag[]::new);

    private static final boolean TOOLTIPS = Api.has(ItemMeta.class, "setHideTooltip", boolean.class);
    private static final boolean GLINT = Api.has(ItemMeta.class, "setEnchantmentGlintOverride", Boolean.class);
    private static final boolean SKULL_PLAYERS = Api.has(SkullMeta.class, "setOwningPlayer", OfflinePlayer.class);

    /** Da 1.12 à 1.16, pôr o rosto na cabeça para o servidor até a Mojang responder. A resposta vale por uma hora. */
    private static final boolean SLOW_FACES = SKULL_PLAYERS && !Api.has("org.bukkit.entity.Axolotl");
    private static final long FACE_LIFETIME = TimeUnit.MINUTES.toNanos(50);

    /** Quando cada rosto foi buscado. */
    private final Map<UUID, Long> faces = new ConcurrentHashMap<>();
    private final Server server;

    ItemRenderer(Server server) {
        this.server = server;
    }

    @SuppressWarnings("deprecation")
    ItemStack render(MenuSettings.Item item, Look look, TagResolver placeholders) {
        ItemStack stack = (look.icon() == null ? item.icon() : look.icon()).clone();
        Items.edit(stack, ItemMeta.class, meta -> {
            Platform.current().describe(meta, text(item.name(), placeholders), item.lore().stream().flatMap(line -> lines(line, look.text(), placeholders)).toList());
            meta.addItemFlags(EXTRAS);
            // Sem nome nem descrição, o jogo mostraria uma caixinha vazia ao passar o mouse.
            if (TOOLTIPS) {
                meta.setHideTooltip(item.name().isBlank() && item.lore().isEmpty());
            }
            if (item.glowing() || look.glowing()) {
                if (GLINT) {
                    meta.setEnchantmentGlintOverride(true);
                } else {
                    // O nome do encantamento já está escondido.
                    meta.addEnchant(Enchantment.LURE, 1, true);
                }
            }
            if (look.head() != null && meta instanceof SkullMeta skull) {
                OfflinePlayer owner = server.getOfflinePlayer(look.head());
                if (SKULL_PLAYERS) {
                    if (!SLOW_FACES || hasFace(stack.clone(), owner)) {
                        skull.setOwningPlayer(owner);
                    }
                } else {
                    skull.setOwner(owner.getName());
                }
            }
        });
        return stack;
    }

    /**
     * Busca o rosto fora da thread principal, se ele ainda não veio.
     *
     * <p>shortcut: na primeira vez a cabeça aparece sem rosto, até o menu ser aberto de novo; se incomodar, redesenhar
     * o menu quando a busca terminar.
     */
    private boolean hasFace(ItemStack head, OfflinePlayer owner) {
        Long found = faces.get(owner.getUniqueId());
        if (found != null && System.nanoTime() - found < FACE_LIFETIME) {
            return true;
        }
        CompletableFuture.runAsync(() -> {
            Items.edit(head, SkullMeta.class, meta -> meta.setOwningPlayer(owner));
            server.createInventory(null, 9).setItem(0, head);   // é aqui que o servidor pergunta à Mojang
            faces.put(owner.getUniqueId(), System.nanoTime());
        });
        return false;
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
