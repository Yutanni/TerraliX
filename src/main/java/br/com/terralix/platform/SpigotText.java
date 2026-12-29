package br.com.terralix.platform;

import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.jspecify.annotations.Nullable;

/**
 * Converte os textos do plugin para os dois formatos que o Spigot entende: componentes do BungeeCord,
 * que têm cliques, e textos com {@code §}, que só têm cores.
 */
final class SpigotText {

    private static final Map<ClickEvent.Action<?>, net.md_5.bungee.api.chat.ClickEvent.Action> CLICKS = Map.of(
            ClickEvent.Action.RUN_COMMAND, net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND,
            ClickEvent.Action.SUGGEST_COMMAND, net.md_5.bungee.api.chat.ClickEvent.Action.SUGGEST_COMMAND,
            ClickEvent.Action.OPEN_URL, net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL,
            ClickEvent.Action.COPY_TO_CLIPBOARD, net.md_5.bungee.api.chat.ClickEvent.Action.COPY_TO_CLIPBOARD);

    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder()
            .character(LegacyComponentSerializer.SECTION_CHAR).hexColors().useUnusualXRepeatedCharacterHexFormat()
            .flattener(ComponentFlattener.basic().toBuilder()
                    .mapper(TranslatableComponent.class, SpigotText::readable).build()).build();

    private SpigotText() {
    }

    /** O texto com {@code §}. */
    static String section(Component text) {
        return SECTION.serialize(text);
    }

    static String plain(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text);
    }

    /** Itens e placas do Spigot não aceitam nomes traduzidos pelo jogo, então "block.minecraft.oak_log" vira "Oak Log". */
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

    static BaseComponent bungee(Component text) {
        BaseComponent converted = switch (text) {
            case TextComponent plain -> new net.md_5.bungee.api.chat.TextComponent(plain.content());
            case TranslatableComponent translated -> new net.md_5.bungee.api.chat.TranslatableComponent(translated.key(),
                    translated.arguments().stream().map(argument -> bungee(argument.asComponent())).toArray());
            case KeybindComponent key -> new net.md_5.bungee.api.chat.KeybindComponent(key.keybind());
            default -> new net.md_5.bungee.api.chat.TextComponent(plain(text.children(java.util.List.of())));
        };
        TextColor color = text.color();
        if (color != null) {
            converted.setColor(ChatColor.of(color.asHexString()));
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
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT, new Text(new BaseComponent[] {bungee(shown)})));
        }
        text.children().forEach(child -> converted.addExtra(bungee(child)));
        return converted;
    }

    private static @Nullable Boolean state(Component text, TextDecoration decoration) {
        return switch (text.decoration(decoration)) {
            case TRUE -> true;
            case FALSE -> false;
            case NOT_SET -> null;
        };
    }
}
