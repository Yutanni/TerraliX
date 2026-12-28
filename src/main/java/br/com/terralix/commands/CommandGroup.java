package br.com.terralix.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;

/** Comandos de um mesmo assunto, que {@link TerrenoCommand} e o servidor encaixam nas árvores deles. */
public interface CommandGroup {

    /** Subcomandos de {@code /terreno}. */
    default List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of();
    }

    /** Subcomandos de {@code /terreno admin}. */
    default List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of();
    }

    /** Comandos próprios, como {@code /home}. */
    default List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of();
    }
}
