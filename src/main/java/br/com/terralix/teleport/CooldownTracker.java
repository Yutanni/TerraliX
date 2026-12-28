package br.com.terralix.teleport;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Intervalos entre dois usos da mesma coisa, por jogador. Continuam valendo para quem sai e volta. */
public final class CooldownTracker {

    private record Use(UUID player, String key) {
    }

    private final Map<Use, Long> endings = new HashMap<>();

    /** Zero se já pode usar de novo. */
    public Duration remaining(UUID player, String key) {
        Long end = endings.get(new Use(player, key));
        long left = end == null ? 0 : end - System.nanoTime();
        return left > 0 ? Duration.ofNanos(left) : Duration.ZERO;
    }

    public void start(UUID player, String key, Duration duration) {
        long now = System.nanoTime();
        endings.values().removeIf(end -> end - now <= 0);
        if (duration.isPositive()) {
            endings.put(new Use(player, key), now + duration.toNanos());
        }
    }

    public void clear() {
        endings.clear();
    }
}
