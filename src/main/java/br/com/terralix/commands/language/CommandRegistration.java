package br.com.terralix.commands.language;

import br.com.terralix.config.CommandNames;
import br.com.terralix.config.ConfigException;
import br.com.terralix.config.Language;
import br.com.terralix.config.YamlFiles;
import br.com.terralix.platform.Platform;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Registra os comandos no idioma do servidor. */
public final class CommandRegistration {

    private final Supplier<List<LiteralCommandNode<CommandSender>>> originals;
    private final @Nullable CommandLanguage<CommandSender> language;

    /** @param originals monta os comandos em português, com o principal primeiro */
    public CommandRegistration(Plugin plugin, Supplier<List<LiteralCommandNode<CommandSender>>> originals)
            throws ConfigException {
        this.originals = originals;
        this.language = Language.current() == Language.PORTUGUESE ? null : new CommandLanguage<>(
                YamlFiles.bundledYaml(plugin, Language.current().file("commands.yml")), originals.get());
    }

    /** Como os comandos aparecem nas mensagens e nos menus. */
    public CommandNames names() {
        return language == null ? CommandNames.ORIGINAL : language;
    }

    /** Todos os comandos, montados de novo. */
    public List<Platform.RootCommand> commands() {
        List<Platform.RootCommand> commands = new ArrayList<>();
        Set<String> names = new HashSet<>();
        if (language != null) {
            List<LiteralCommandNode<CommandSender>> translated = language.commands();
            commands.add(new Platform.RootCommand(translated.getFirst(), "TerraliX main command", List.of("claims")));
            translated.stream().skip(1).forEach(node -> commands.add(new Platform.RootCommand(node, "TerraliX command", List.of())));
            translated.forEach(node -> names.add(node.getName()));
        }
        // Os nomes em português continuam valendo, menos os que são iguais nos dois idiomas.
        List<LiteralCommandNode<CommandSender>> nodes = originals.get();
        commands.add(new Platform.RootCommand(nodes.getFirst(), "Comando principal do TerraliX", List.of("terrenos")));
        nodes.stream().skip(1).filter(node -> !names.contains(node.getName()))
                .forEach(node -> commands.add(new Platform.RootCommand(node, "Comando do TerraliX", List.of())));
        return commands;
    }
}
