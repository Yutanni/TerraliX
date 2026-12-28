package br.com.terralix.social.activity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Leva o que acontece nos módulos a quem se interessa, sem um conhecer o outro. Roda na thread
 * principal.
 */
public final class Activities {

    @FunctionalInterface
    public interface Listener {

        /** @param other a outra pessoa envolvida, se houver */
        void happened(Activity activity, UUID player, @Nullable UUID other);
    }

    private final List<Listener> listeners = new ArrayList<>();

    public void listen(Listener listener) {
        listeners.add(listener);
    }

    public void forget(Listener listener) {
        listeners.remove(listener);
    }

    public void record(Activity activity, UUID player) {
        record(activity, player, null);
    }

    public void record(Activity activity, UUID player, @Nullable UUID other) {
        List.copyOf(listeners).forEach(listener -> listener.happened(activity, player, other));
    }
}
