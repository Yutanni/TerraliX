package br.com.terralix.protection;

import br.com.terralix.platform.Platform;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.jspecify.annotations.Nullable;

/**
 * Impede a entrada de jogadores enquanto a proteção estiver parada por uma falha. Sem isso, um
 * erro no banco deixaria todos os terrenos abertos até alguém ler o console.
 */
public final class LoginLock implements Listener {

    /** Lido por threads de conexão. */
    private volatile @Nullable Component reason;

    public void lock(Component message) {
        reason = message;
    }

    public void unlock() {
        reason = null;
    }

    public boolean isLocked() {
        return reason != null;
    }

    @EventHandler
    void onLogin(AsyncPlayerPreLoginEvent event) {
        Component message = reason;
        if (message != null) {
            Platform.current().deny(event, message);
        }
    }
}
