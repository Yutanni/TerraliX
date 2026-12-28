package br.com.terralix.permissions.invite;

import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Module;
import br.com.terralix.utils.Tasks;
import java.time.Duration;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Liga membros e convites. Os cargos já dados continuam valendo com ele desligado. */
public final class MembersModule implements Module {

    public static final String ID = "membros";

    private static final Duration CHECK_INTERVAL = Duration.ofMinutes(1);

    private final Plugin plugin;
    private final InviteService invites;
    private final InviteNotifier notifier;
    private final Tasks tasks;
    private final Logger logger;

    private @Nullable BukkitTask expiration;

    public MembersModule(Plugin plugin, InviteService invites, InviteNotifier notifier, Tasks tasks, Logger logger) {
        this.plugin = plugin;
        this.invites = invites;
        this.notifier = notifier;
        this.tasks = tasks;
        this.logger = logger;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        invites.activate();
        plugin.getServer().getPluginManager().registerEvents(notifier, plugin);
        expiration = tasks.repeat(CHECK_INTERVAL, this::expire);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(notifier);
        if (expiration != null) {
            expiration.cancel();
            expiration = null;
        }
        invites.deactivate();
    }

    private void expire() {
        invites.expire().whenComplete((expired, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Falha ao encerrar convites vencidos.", error);
            } else {
                expired.forEach(notifier::expired);
            }
        });
    }
}
