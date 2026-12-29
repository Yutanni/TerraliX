package br.com.terralix.platform.paper;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;

/** Copia uma árvore de comandos do plugin para o tipo que o Paper usa, no qual quem digita vem dentro de outro objeto. */
final class PaperCommands {

    private PaperCommands() {
    }

    static LiteralCommandNode<CommandSourceStack> convert(LiteralCommandNode<CommandSender> node) {
        return (LiteralCommandNode<CommandSourceStack>) copy(node).build();
    }

    private static ArgumentBuilder<CommandSourceStack, ?> copy(CommandNode<CommandSender> node) {
        ArgumentBuilder<CommandSourceStack, ?> copy = node instanceof ArgumentCommandNode<CommandSender, ?> argument
                ? argument(argument) : LiteralArgumentBuilder.literal(node.getName());
        copy.requires(source -> node.canUse(source.getSender()));
        if (node.getCommand() != null) {
            copy.executes(context -> node.getCommand().run(convert(context)));
        }
        node.getChildren().forEach(child -> copy.then(copy(child)));
        return copy;
    }

    private static <T> RequiredArgumentBuilder<CommandSourceStack, T> argument(ArgumentCommandNode<CommandSender, T> node) {
        RequiredArgumentBuilder<CommandSourceStack, T> copy = RequiredArgumentBuilder.argument(node.getName(), node.getType());
        SuggestionProvider<CommandSender> suggestions = node.getCustomSuggestions();
        return suggestions == null ? copy
                : copy.suggests((context, builder) -> suggestions.getSuggestions(convert(context), builder));
    }

    /**
     * O mesmo comando já lido, com outro objeto no lugar de quem digitou. O tipo de quem digita só existe
     * para o compilador: o Brigadier apenas guarda o objeto.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static CommandContext<CommandSender> convert(CommandContext<CommandSourceStack> context) {
        return ((CommandContext) context).copyFor(context.getSource().getSender());
    }
}
