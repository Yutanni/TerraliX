package br.com.terralix.admin;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.commands.Permissions;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Administradores que ligaram o bypass. Ele se desliga quando a pessoa sai do servidor. */
public final class BypassService implements Listener {

    private final Set<UUID> active = new HashSet<>();
    private final AuditLog audit;

    public BypassService(AuditLog audit) {
        this.audit = audit;
    }

    /** @return se o bypass ficou ligado */
    public boolean toggle(Player player) {
        boolean enabled = !active.remove(player.getUniqueId());
        if (enabled) {
            active.add(player.getUniqueId());
        }
        audit.record(new AuditLog.Entry(null, player.getUniqueId(), enabled ? "BYPASS_ON" : "BYPASS_OFF",
                AuditLog.Position.of(player.getLocation()), null));
        return enabled;
    }

    /** Quem perde a permissão perde o bypass na hora, mesmo que ele esteja ligado. */
    public boolean isActive(Player player) {
        return active.contains(player.getUniqueId()) && player.hasPermission(Permissions.ADMIN_BYPASS);
    }

    public void clear() {
        active.clear();
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        active.remove(event.getPlayer().getUniqueId());
    }
}
