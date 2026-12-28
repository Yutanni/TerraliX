package br.com.terralix.teleport;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.jspecify.annotations.Nullable;

/**
 * Um teleporte pedido por um jogador.
 *
 * @param destination consultado na hora de ir, porque um jogador de destino pode ter andado
 * @param host        quem está recebendo a pessoa, se houver; decide a entrada em terrenos fechados
 * @param cooldownKey o que fica em intervalo depois da chegada
 * @param cooldown    intervalo próprio, ou {@code null} para o do tipo
 * @param inBlock     se dá para se mexer sem sair do bloco, como em um portal
 * @param forced      se a administração mandou ir: sem espera, intervalo nem restrição
 * @param arrived     chamado depois da chegada
 */
public record Trip(TeleportKind kind, Supplier<Optional<Location>> destination, @Nullable UUID host,
                   String cooldownKey, @Nullable Duration cooldown, double price, boolean inBlock,
                   boolean forced, Runnable arrived) {

    public static Trip to(TeleportKind kind, Supplier<Optional<Location>> destination) {
        return new Trip(kind, destination, null, kind.id(), null, 0, false, false, () -> { });
    }

    public Trip hostedBy(@Nullable UUID newHost) {
        return new Trip(kind, destination, newHost, cooldownKey, cooldown, price, inBlock, forced, arrived);
    }

    public Trip costing(double newPrice) {
        return new Trip(kind, destination, host, cooldownKey, cooldown, newPrice, inBlock, forced, arrived);
    }

    public Trip withCooldown(String key, @Nullable Duration duration) {
        return new Trip(kind, destination, host, key, duration, price, inBlock, forced, arrived);
    }

    /** Quem entra andando em um portal não para no mesmo instante. */
    public Trip movingInBlock() {
        return new Trip(kind, destination, host, cooldownKey, cooldown, price, true, forced, arrived);
    }

    public Trip force() {
        return new Trip(kind, destination, host, cooldownKey, cooldown, price, inBlock, true, arrived);
    }

    public Trip then(Runnable action) {
        return new Trip(kind, destination, host, cooldownKey, cooldown, price, inBlock, forced, action);
    }
}
