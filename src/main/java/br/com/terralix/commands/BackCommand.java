package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;

import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportModule;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.teleport.back.BackService;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import org.bukkit.entity.Player;

/** O comando {@code /back}. */
public final class BackCommand implements CommandGroup {

    private final CommandSupport support;
    private final BackService back;
    private final TeleportService teleports;

    public BackCommand(CommandSupport support, BackService back, TeleportService teleports) {
        this.support = support;
        this.back = back;
        this.teleports = teleports;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(action("back", Permissions.BACK, support.player(TeleportModule.ID, this::back)));
    }

    private void back(Player player) {
        back.placeOf(player).ifPresentOrElse(
                place -> teleports.start(player, Trip.to(TeleportKind.BACK, () -> place.in(player.getServer()))
                        .then(() -> support.send(player, "back.voltou"))),
                () -> support.send(player, "back.nenhum"));
    }
}
