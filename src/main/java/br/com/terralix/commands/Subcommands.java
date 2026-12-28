package br.com.terralix.commands;

import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.function.Consumer;
import org.bukkit.command.CommandSender;

/** Peças comuns às árvores de comando. */
final class Subcommands {

    private Subcommands() {
    }

    /** Um subcomando sem argumentos que exige uma permissão. */
    static LiteralArgumentBuilder<CommandSourceStack> action(
            String name, String permission, Consumer<CommandSender> handler) {
        return literal(name)
                .requires(source -> has(source, permission))
                .executes(context -> {
                    handler.accept(context.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                });
    }

    static boolean has(CommandSourceStack source, String permission) {
        return source.getSender().hasPermission(permission);
    }
}
