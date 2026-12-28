package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.social.chat.ClaimChat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Player;

/** {@code /terreno chat}: conversar só com quem faz parte do terreno. */
public final class ChatCommands implements CommandGroup {

    private final CommandSupport support;
    private final ClaimChat chat;

    public ChatCommands(CommandSupport support, ClaimChat chat) {
        this.support = support;
        this.chat = chat;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(action("chat", Permissions.CLAIM_CHAT, support.player(ClaimChat.MODULE, this::toggle))
                .then(argument("mensagem", greedyString()).executes(support.run(ClaimChat.MODULE,
                        (p, c) -> find(p).ifPresent(claim -> chat.say(p, claim, getString(c, "mensagem").strip()))))));
    }

    private Optional<Claim> find(Player player) {
        Optional<Claim> claim = chat.choose(player);
        if (claim.isEmpty()) {
            support.send(player, "chat.onde");
        }
        return claim;
    }

    private void toggle(Player player) {
        Optional<Claim> fixed = chat.fixedOn(player);
        if (fixed.isPresent()) {
            chat.release(player);
            support.send(player, "chat.desligado", unparsed("terreno", fixed.get().name()));
            return;
        }
        find(player).ifPresent(claim -> {
            chat.fix(player, claim);
            support.send(player, "chat.ligado", unparsed("terreno", claim.name()));
        });
    }
}
