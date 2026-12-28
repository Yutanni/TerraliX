package br.com.terralix.claims;

import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Dá blocos a quem joga. Um minuto parado, sem andar nem olhar para outro lado, não conta. */
public final class BalanceModule implements Module, Listener {

    private static final Duration STEP = Duration.ofMinutes(1);
    private static final int STEPS_PER_SAVE = 5;

    private final Map<UUID, Location> lastSeen = new HashMap<>();
    private final Context context;
    private final BlockBalance balances;

    private @Nullable BukkitTask clock;
    private int steps;

    public BalanceModule(Context context, BlockBalance balances) {
        this.context = context;
        this.balances = balances;
    }

    @Override
    public String id() {
        return BlockBalance.MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        balances.start();
        context.listen(this);
        clock = context.tasks().repeat(STEP, this::step);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(this);
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
        context.logFailure(balances.save(), "Falha ao gravar o saldo de blocos.");
        balances.stop();
        lastSeen.clear();
    }

    private void step() {
        for (Player player : context.server().getOnlinePlayers()) {
            Location now = player.getLocation();
            Location before = lastSeen.put(player.getUniqueId(), now);
            if (before != null && !before.equals(now)) {
                balances.addPlayed(player.getUniqueId(), (double) STEP.toSeconds() / Duration.ofHours(1).toSeconds());
            }
        }
        if (++steps % STEPS_PER_SAVE == 0) {
            context.logFailure(balances.save(), "Falha ao gravar o saldo de blocos.");
        }
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        lastSeen.remove(event.getPlayer().getUniqueId());
    }
}
