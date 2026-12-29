package br.com.terralix.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Comandos de um mesmo assunto, que {@link TerrenoCommand} e o servidor encaixam nas árvores deles. */
public interface CommandGroup {

    /** Subcomandos de {@code /terreno}. */
    default List<LiteralArgumentBuilder<CommandSender>> claimNodes() {
        return List.of();
    }

    /** Subcomandos de {@code /terreno admin}. */
    default List<LiteralArgumentBuilder<CommandSender>> adminNodes() {
        return List.of();
    }

    /** Comandos próprios, como {@code /home}. */
    default List<LiteralArgumentBuilder<CommandSender>> rootNodes() {
        return List.of();
    }
}
