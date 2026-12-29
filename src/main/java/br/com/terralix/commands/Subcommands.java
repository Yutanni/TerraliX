package br.com.terralix.commands;

import static br.com.terralix.commands.Nodes.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.Consumer;
import org.bukkit.command.CommandSender;

/** Peças comuns às árvores de comando. */
final class Subcommands {

    private Subcommands() {
    }

    /** Um subcomando sem argumentos que exige uma permissão. */
    static LiteralArgumentBuilder<CommandSender> action(
            String name, String permission, Consumer<CommandSender> handler) {
        return literal(name)
                .requires(source -> has(source, permission))
                .executes(context -> {
                    handler.accept(context.getSource());
                    return Command.SINGLE_SUCCESS;
                });
    }

    static boolean has(CommandSender source, String permission) {
        return source.hasPermission(permission);
    }
}
