package br.com.terralix.protection;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Module;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.utils.Api;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Liga a proteção dos terrenos. */
public final class ProtectionModule implements Module {

    public static final String ID = "protecao";

    private final Plugin plugin;
    private final BlockProtectionListener blocks;
    private final NewerEventsListener newer;
    private final @Nullable GolemGuard golems;
    private final List<Listener> listeners;

    public ProtectionModule(Plugin plugin, ClaimService claims, ClaimAccess access, AuditLog audit,
                            Supplier<Settings> settings, Supplier<Messages> messages, IntrusionAlerts alerts) {
        this.plugin = plugin;
        ClaimGuard guard = new ClaimGuard(claims, access, audit, settings, messages, alerts);
        this.blocks = new BlockProtectionListener(guard);
        EntityProtectionListener entities = new EntityProtectionListener(guard);
        ClaimFlagListener flags = new ClaimFlagListener(guard);
        this.newer = new NewerEventsListener(plugin, guard, entities, flags);
        this.golems = Api.has("org.bukkit.entity.CopperGolem") ? new GolemGuard(plugin, guard, settings) : null;
        this.listeners = List.of(blocks, new WorldProtectionListener(guard, settings), entities, flags, alerts);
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
        for (Listener listener : listeners) {
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        }
        blocks.start(plugin);
        newer.start();
        if (golems != null) {
            golems.start();
        }
    }

    @Override
    public void disable() {
        listeners.forEach(HandlerList::unregisterAll);
        HandlerList.unregisterAll(newer);
        if (golems != null) {
            HandlerList.unregisterAll(golems);
        }
    }
}
