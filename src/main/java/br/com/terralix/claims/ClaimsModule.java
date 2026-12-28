package br.com.terralix.claims;

import br.com.terralix.admin.BypassService;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.claims.selection.SelectionListener;
import br.com.terralix.claims.selection.SelectionService;
import br.com.terralix.core.Module;
import br.com.terralix.utils.Tasks;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Liga os terrenos: carrega os dados, registra a seleção e apaga os abandonados antigos. */
public final class ClaimsModule implements Module {

    public static final String ID = "terrenos";

    private static final Duration PURGE_INTERVAL = Duration.ofHours(6);

    private final Plugin plugin;
    private final ClaimService claims;
    private final SelectionService selections;
    private final ClaimHighlights highlights;
    private final SelectionListener selectionListener;
    private final BypassService bypass;
    private final Tasks tasks;
    private final Logger logger;

    private @Nullable BukkitTask purge;

    public ClaimsModule(Plugin plugin, ClaimService claims, SelectionService selections,
                        ClaimHighlights highlights, SelectionListener selectionListener, BypassService bypass,
                        Tasks tasks, Logger logger) {
        this.plugin = plugin;
        this.claims = claims;
        this.selections = selections;
        this.highlights = highlights;
        this.selectionListener = selectionListener;
        this.bypass = bypass;
        this.tasks = tasks;
        this.logger = logger;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void enable() {
        claims.activate();
        plugin.getServer().getPluginManager().registerEvents(selectionListener, plugin);
        plugin.getServer().getPluginManager().registerEvents(bypass, plugin);
        purgeAbandoned();
        purge = tasks.repeat(PURGE_INTERVAL, this::purgeAbandoned);
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(selectionListener);
        HandlerList.unregisterAll(bypass);
        highlights.clearAll();
        selections.clearAll();
        bypass.clear();
        if (purge != null) {
            purge.cancel();
            purge = null;
        }
        claims.deactivate();
    }

    private void purgeAbandoned() {
        claims.purgeAbandoned().whenComplete((purged, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Falha ao apagar terrenos abandonados antigos.", error);
            } else if (purged > 0) {
                logger.info("Terrenos abandonados apagados por prazo: " + purged + ".");
            }
        });
    }
}
