package br.com.terralix.platform;

import br.com.terralix.utils.Api;
import java.util.Locale;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import org.jspecify.annotations.Nullable;

/**
 * Converte os textos do plugin para os dois formatos que o Spigot entende: componentes do BungeeCord,
 * que têm cliques, e textos com {@code §}, que só têm cores.
 */
final class SpigotText {

    /** Antes da 1.16, só as 16 cores do jogo. */
    private static final boolean ANY_COLOR = Api.has(ChatColor.class, "of", String.class);
    private static final boolean COPIES = Api.has("net.md_5.bungee.api.chat.hover.content.Text");
    private static final boolean KEYBINDS = Api.has("net.md_5.bungee.api.chat.KeybindComponent");

    private static final Map<ClickEvent.Action<?>, net.md_5.bungee.api.chat.ClickEvent.Action> CLICKS = Map.of(
            ClickEvent.Action.RUN_COMMAND, net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND,
            ClickEvent.Action.SUGGEST_COMMAND, net.md_5.bungee.api.chat.ClickEvent.Action.SUGGEST_COMMAND,
            ClickEvent.Action.OPEN_URL, net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL,
            ClickEvent.Action.COPY_TO_CLIPBOARD, net.md_5.bungee.api.chat.ClickEvent.Action.valueOf(
                    COPIES ? "COPY_TO_CLIPBOARD" : "SUGGEST_COMMAND"));

    private static final LegacyComponentSerializer SECTION = section();

    private SpigotText() {
    }

    private static LegacyComponentSerializer section() {
        LegacyComponentSerializer.Builder builder = LegacyComponentSerializer.builder()
                .character(LegacyComponentSerializer.SECTION_CHAR).flattener(ComponentFlattener.basic().toBuilder()
                        .mapper(TranslatableComponent.class, SpigotText::readable).build());
        return (ANY_COLOR ? builder.hexColors().useUnusualXRepeatedCharacterHexFormat() : builder).build();
    }

    /** O texto com {@code §}. */
    static String section(Component text) {
        return SECTION.serialize(text);
    }

    static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    /** Onde o Spigot não aceita nomes traduzidos pelo jogo, e em tudo até a 1.12, que usa outras chaves, "block.minecraft.oak_log" vira "Oak Log". */
    private static String readable(TranslatableComponent text) {
        String id = text.key().substring(text.key().lastIndexOf('.') + 1);
        StringBuilder name = new StringBuilder();
        for (String word : id.split("_")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.toString();
    }

    @SuppressWarnings("deprecation")
    static BaseComponent bungee(Component text) {
        BaseComponent converted = switch (text) {
            case TextComponent plain -> new net.md_5.bungee.api.chat.TextComponent(plain.content());
            case TranslatableComponent translated when !Api.FLATTENED ->
                    new net.md_5.bungee.api.chat.TextComponent(readable(translated));
            case TranslatableComponent translated -> new net.md_5.bungee.api.chat.TranslatableComponent(translated.key(),
                    translated.arguments().stream().map(argument -> bungee(argument.asComponent())).toArray());
            case KeybindComponent key when KEYBINDS -> Keybinds.of(key);
            default -> new net.md_5.bungee.api.chat.TextComponent(plain(text.children(java.util.List.of())));
        };
        TextColor color = text.color();
        if (color != null) {
            converted.setColor(ANY_COLOR ? ChatColor.of(color.asHexString())
                    : ChatColor.valueOf(NamedTextColor.nearestTo(color).toString().toUpperCase(Locale.ROOT)));
        }
        converted.setBold(state(text, TextDecoration.BOLD));
        converted.setItalic(state(text, TextDecoration.ITALIC));
        converted.setUnderlined(state(text, TextDecoration.UNDERLINED));
        converted.setStrikethrough(state(text, TextDecoration.STRIKETHROUGH));
        converted.setObfuscated(state(text, TextDecoration.OBFUSCATED));
        converted.setInsertion(text.insertion());
        ClickEvent<?> click = text.clickEvent();
        if (click != null && CLICKS.containsKey(click.action()) && click.payload() instanceof ClickEvent.Payload.Text target) {
            converted.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(CLICKS.get(click.action()), target.value()));
        }
        HoverEvent<?> hover = text.hoverEvent();
        if (hover != null && hover.value() instanceof Component shown) {
            converted.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT, new BaseComponent[] {bungee(shown)}));
        }
        text.children().forEach(child -> converted.addExtra(bungee(child)));
        return converted;
    }

    /** À parte porque a classe só existe da 1.12 em diante, e o Java a procura ao carregar quem a usa. */
    private static final class Keybinds {

        static BaseComponent of(KeybindComponent key) {
            return new net.md_5.bungee.api.chat.KeybindComponent(key.keybind());
        }
    }

    private static @Nullable Boolean state(Component text, TextDecoration decoration) {
        return switch (text.decoration(decoration)) {
            case TRUE -> true;
            case FALSE -> false;
            case NOT_SET -> null;
        };
    }
}
