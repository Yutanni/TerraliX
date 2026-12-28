package br.com.terralix.commands.language;

import br.com.terralix.config.CommandNames;
import br.com.terralix.config.ConfigException;
import br.com.terralix.config.Language;
import br.com.terralix.config.YamlFiles;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Registra os comandos no idioma do servidor. */
public final class CommandRegistration {

    private final Supplier<List<LiteralCommandNode<CommandSourceStack>>> originals;
    private final @Nullable CommandLanguage<CommandSourceStack> language;

    /** @param originals monta os comandos em português, com o principal primeiro */
    public CommandRegistration(Plugin plugin, Supplier<List<LiteralCommandNode<CommandSourceStack>>> originals)
            throws ConfigException {
        this.originals = originals;
        this.language = Language.current() == Language.PORTUGUESE ? null : new CommandLanguage<>(
                YamlFiles.bundledYaml(plugin, Language.current().file("commands.yml")), originals.get());
    }

    /** Como os comandos aparecem nas mensagens e nos menus. */
    public CommandNames names() {
        return language == null ? CommandNames.ORIGINAL : language;
    }

    public void register(Commands registrar) {
        Set<String> names = new HashSet<>();
        if (language != null) {
            List<LiteralCommandNode<CommandSourceStack>> translated = language.commands();
            registrar.register(translated.getFirst(), "TerraliX main command", List.of("claims"));
            translated.stream().skip(1).forEach(node -> registrar.register(node, "TerraliX command"));
            translated.forEach(node -> names.add(node.getName()));
        }
        // Os nomes em português continuam valendo, menos os que são iguais nos dois idiomas.
        List<LiteralCommandNode<CommandSourceStack>> nodes = originals.get();
        registrar.register(nodes.getFirst(), "Comando principal do TerraliX", List.of("terrenos"));
        nodes.stream().skip(1).filter(node -> !names.contains(node.getName()))
                .forEach(node -> registrar.register(node, "Comando do TerraliX"));
    }
}
