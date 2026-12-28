package br.com.terralix.commands;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Pedidos que só acontecem depois de uma segunda resposta. Cada jogador tem no máximo um em
 * aberto: um novo toma o lugar do anterior.
 *
 * @param <T> o que foi pedido
 */
final class Confirmations<T> {

    private record Pending<T>(T request, long expiresAt) {

        boolean isExpired(long now) {
            return now - expiresAt > 0;
        }
    }

    private final Map<UUID, Pending<T>> pending = new HashMap<>();
    private final Duration duration;

    Confirmations(Duration duration) {
        this.duration = duration;
    }

    void ask(UUID player, T request) {
        long now = System.nanoTime();
        pending.values().removeIf(old -> old.isExpired(now));
        pending.put(player, new Pending<>(request, now + duration.toNanos()));
    }

    /** Retira o pedido, que só pode ser confirmado uma vez. Vazio se não há ou se já expirou. */
    Optional<T> take(UUID player) {
        Pending<T> found = pending.remove(player);
        return found == null || found.isExpired(System.nanoTime()) ? Optional.empty() : Optional.of(found.request());
    }
}
