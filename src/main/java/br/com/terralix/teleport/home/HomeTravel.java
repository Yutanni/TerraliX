package br.com.terralix.teleport.home;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.Messages;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.entity.Player;

/** Leva um jogador a uma home e anota a ida. */
public final class HomeTravel {

    private final TeleportService teleports;
    private final HomeService homes;
    private final Server server;
    private final Supplier<Messages> messages;
    private final Logger logger;

    public HomeTravel(TeleportService teleports, HomeService homes, Server server, Supplier<Messages> messages,
                      Logger logger) {
        this.teleports = teleports;
        this.homes = homes;
        this.server = server;
        this.messages = messages;
        this.logger = logger;
    }

    public void go(Player player, Home home) {
        // O dono da home é quem recebe: se a home fica no terreno dele, os amigos também entram.
        teleports.start(player, Trip.to(TeleportKind.HOME, () -> home.place().in(server)).hostedBy(home.owner())
                .then(() -> {
                    messages.get().send(player, "home.chegou", unparsed("home", home.name()));
                    homes.recordUse(home, player.getUniqueId()).whenComplete((ignored, error) -> {
                        if (error != null) {
                            logger.log(Level.WARNING, "Uma ida à home " + home.id() + " não entrou no histórico.", error);
                        }
                    });
                }));
    }
}
