package br.com.terralix.platform;

import br.com.terralix.config.Language;
import br.com.terralix.utils.Api;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.List;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Uma árvore de comandos do Brigadier vista pelo servidor como um comando comum, que é o que o Spigot aceita. */
final class SpigotCommand extends Command implements PluginIdentifiableCommand {

    private static final int CONTEXT = 10;

    private final CommandDispatcher<CommandSender> dispatcher = new CommandDispatcher<>();
    private final LiteralCommandNode<CommandSender> node;
    private final Plugin plugin;

    SpigotCommand(Plugin plugin, Platform.RootCommand command) {
        super(command.node().getName(), command.description(), "/" + command.node().getName(), command.aliases());
        this.plugin = plugin;
        this.node = command.node();
        dispatcher.getRoot().addChild(node);
    }

    @Override
    public Plugin getPlugin() {
        return plugin;
    }

    /**
     * Sem permissão, o comando nem aparece para o jogador. O servidor também pergunta com um autor vazio, que
     * não tem permissão nenhuma, e se a resposta for não, o jogo pede uma confirmação a cada clique em um botão
     * do chat. Quem não é jogador não vê a lista de comandos, e {@link #execute} confere a permissão de todos.
     */
    @Override
    public boolean testPermissionSilent(CommandSender target) {
        return !(target instanceof Player) || node.canUse(target);
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        if (!plugin.isEnabled()) {
            return false;
        }
        String line = line(args);
        try {
            dispatcher.execute(line, sender);
        } catch (CommandSyntaxException e) {
            explain(sender, e);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Falha ao executar /" + line + ".", e);
            Platform.current().send(sender, message("command.failed", "O comando falhou.", "The command failed."));
        }
        return true;
    }

    private String line(String[] args) {
        return args.length == 0 ? getName() : getName() + " " + String.join(" ", args);
    }

    /** O jogo só tem estes textos a partir da 1.13. */
    private static Component message(String key, String portuguese, String english) {
        return Api.FLATTENED ? Component.translatable(key, NamedTextColor.RED)
                : Component.text(Language.current() == Language.ENGLISH ? english : portuguese, NamedTextColor.RED);
    }

    /** O mesmo aviso que o jogo mostra, no idioma de cada jogador. */
    private static void explain(CommandSender sender, CommandSyntaxException error) {
        boolean unknown = error.getType() == CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument();
        boolean incomplete = error.getType() == CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand();
        Platform.current().send(sender, unknown || incomplete
                ? unknown ? message("command.unknown.argument", "Argumento incorreto:", "Incorrect argument:")
                        : message("command.unknown.command", "Comando incompleto ou desconhecido:", "Unknown or incomplete command:")
                : Component.text(error.getRawMessage().getString(), NamedTextColor.RED));
        String input = error.getInput();
        if (input == null || error.getCursor() < 0) {
            return;
        }
        int cursor = Math.min(input.length(), error.getCursor());
        String before = input.substring(Math.max(0, cursor - CONTEXT), cursor);
        Platform.current().send(sender, Component.text((cursor > CONTEXT ? "..." : "") + before, NamedTextColor.GRAY)
                .append(Component.text(input.substring(cursor), NamedTextColor.RED, TextDecoration.UNDERLINED))
                .append(message("command.context.here", "<--[AQUI]", "<--[HERE]").decorate(TextDecoration.ITALIC))
                .clickEvent(ClickEvent.suggestCommand("/" + input)));
    }

    /** O Spigot troca só a última palavra, então cada sugestão é cortada para começar nela. */
    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        String line = line(args);
        int word = line.lastIndexOf(' ') + 1;
        Suggestions found = dispatcher.getCompletionSuggestions(dispatcher.parse(line, sender))
                .getNow(new Suggestions(com.mojang.brigadier.context.StringRange.at(line.length()), List.of()));
        return found.getList().stream().map(suggestion -> suggestion.apply(line)).filter(full -> full.length() >= word)
                .map(full -> full.substring(word)).toList();
    }
}
