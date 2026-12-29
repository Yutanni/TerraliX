package br.com.terralix.config;

import br.com.terralix.platform.Platform;
import br.com.terralix.players.BedrockPlayers;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/**
 * Textos do messages.yml.
 *
 * <p>Valores vindos de jogadores (nomes, descrições) devem entrar com
 * {@link Placeholder#unparsed}, que os mostra como texto puro. Nunca os junte à mensagem com
 * {@code +}: um nome como {@code <click:run_command:...>} viraria um botão de verdade.
 */
public final class Messages {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final FileConfiguration yaml;
    private final Supplier<CommandNames> commands;
    private final TagResolver prefix;

    public Messages(FileConfiguration yaml, Supplier<CommandNames> commands) {
        this.yaml = yaml;
        this.commands = commands;
        String prefixText = yaml.getString("prefixo");
        this.prefix = Placeholder.parsed("prefixo", prefixText == null ? "" : prefixText);
    }

    /** @throws IllegalArgumentException se a chave não existir nem no messages.yml original */
    public Component get(String key, TagResolver... placeholders) {
        String text = yaml.getString(key);
        if (text == null) {
            throw new IllegalArgumentException("Mensagem inexistente: " + key);
        }
        TagResolver all = TagResolver.resolver(prefix, TagResolver.resolver(placeholders));
        return withCommands(MINI_MESSAGE.deserialize(text, all), all);
    }

    /**
     * O MiniMessage não troca marcadores dentro de um clique, então os comandos são resolvidos aqui. Os
     * cliques são escritos em português em todos os idiomas.
     */
    private Component withCommands(Component component, TagResolver placeholders) {
        Component changed = component;
        ClickEvent<?> click = component.clickEvent();
        if (click != null && click.payload() instanceof ClickEvent.Payload.Text command) {
            String value = commands.get().translate(command.value().contains("<") ? PlainTextComponentSerializer.plainText()
                    .serialize(MINI_MESSAGE.deserialize(command.value(), placeholders)) : command.value());
            changed = component.clickEvent(click.action() == ClickEvent.Action.RUN_COMMAND
                    ? ClickEvent.runCommand(value) : ClickEvent.suggestCommand(value));
        }
        return changed.children(changed.children().stream().map(child -> withCommands(child, placeholders)).toList());
    }

    public boolean has(String key) {
        return yaml.isString(key);
    }

    public void send(CommandSender receiver, String key, TagResolver... placeholders) {
        deliver(receiver, get(key, placeholders));
    }

    /** Envia um texto que já está pronto, do jeito que o jogo de cada um consegue mostrar. */
    public void deliver(CommandSender receiver, Component text) {
        Component translated = clickable(text);
        Platform.current().send(receiver, receiver instanceof Player player && BedrockPlayers.isBedrock(player.getUniqueId())
                ? withoutClicks(translated) : translated);
    }

    /** O texto com os cliques no idioma dos comandos do servidor. */
    public Component clickable(Component text) {
        return withCommands(text, TagResolver.empty());
    }

    /** O comando ou a explicação dele, no idioma do servidor. */
    public String command(String original) {
        return commands.get().translate(original);
    }

    /** Uma palavra que se digita em um comando, no idioma do servidor. */
    public String word(String original) {
        return commands.get().word(original);
    }

    /** No celular e no console, um botão do chat não faz nada. Ao lado de cada um aparece o comando para digitar. */
    private static Component withoutClicks(Component component) {
        ClickEvent<?> click = component.clickEvent();
        if (click == null) {
            return component.children(component.children().stream().map(Messages::withoutClicks).toList());
        }
        if (!(click.payload() instanceof ClickEvent.Payload.Text target)) {
            return component;
        }
        String value = target.value().strip();
        if (PlainTextComponentSerializer.plainText().serialize(component).contains(value)) {
            return component;
        }
        return Component.text().append(component).append(Component.text(" (" + value
                + (click.action() == ClickEvent.Action.SUGGEST_COMMAND ? " ..." : "") + ")", NamedTextColor.GRAY)
                .decoration(TextDecoration.UNDERLINED, false)).build();
    }
}
