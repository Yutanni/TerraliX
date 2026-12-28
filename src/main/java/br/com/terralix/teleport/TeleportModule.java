package br.com.terralix.teleport;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.Messages;
import br.com.terralix.core.Module;
import br.com.terralix.players.PlayersModule;
import br.com.terralix.teleport.back.BackService;
import br.com.terralix.teleport.tpa.TpaRequest;
import br.com.terralix.teleport.tpa.TpaService;
import br.com.terralix.utils.Tasks;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Liga o teleporte: pedidos entre jogadores, {@code /back} e as regras que valem para todos. */
public final class TeleportModule implements Module {

    public static final String ID = "teleporte";

    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(1);

    private final Plugin plugin;
    private final TeleportService teleports;
    private final CombatTracker combat;
    private final TpaService requests;
    private final BackService back;
    private final Tasks tasks;
    private final Supplier<Messages> messages;

    private @Nullable BukkitTask expiration;

    public TeleportModule(Plugin plugin, TeleportService teleports, CombatTracker combat, TpaService requests,
                          BackService back, Tasks tasks, Supplier<Messages> messages) {
        this.plugin = plugin;
        this.teleports = teleports;
        this.combat = combat;
        this.requests = requests;
        this.back = back;
        this.tasks = tasks;
        this.messages = messages;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(PlayersModule.ID);
    }

    @Override
    public void enable() {
        for (Listener listener : listeners()) {
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        }
        expiration = tasks.repeat(CHECK_INTERVAL, this::expire);
    }

    @Override
    public void disable() {
        listeners().forEach(HandlerList::unregisterAll);
        if (expiration != null) {
            expiration.cancel();
            expiration = null;
        }
        teleports.clear();
        combat.clear();
        requests.clear();
        back.close();
    }

    private List<Listener> listeners() {
        return List.of(teleports, combat, requests, back);
    }

    private void expire() {
        for (TpaRequest request : requests.expire()) {
            Player requester = plugin.getServer().getPlayer(request.requester());
            Player target = plugin.getServer().getPlayer(request.target());
            if (requester != null && target != null) {
                messages.get().send(requester, "tpa.expirou", unparsed("jogador", target.getName()));
            }
        }
    }
}
