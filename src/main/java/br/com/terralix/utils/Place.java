package br.com.terralix.utils;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;

/** Um lugar que pode ser gravado. Diferente de {@link Location}, não segura o mundo na memória. */
public record Place(UUID world, double x, double y, double z, float yaw, float pitch) {

    public static Place of(Location location) {
        return new Place(location.getWorld().getUID(), location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    /** Vazio se o mundo não existe mais ou não está carregado. */
    public Optional<Location> in(Server server) {
        World found = server.getWorld(world);
        return found == null ? Optional.empty() : Optional.of(new Location(found, x, y, z, yaw, pitch));
    }

    /** O nome do mundo e os números inteiros, para mostrar a um jogador. */
    public String describe(Server server) {
        World found = server.getWorld(world);
        return (found == null ? "?" : found.getName()) + " (" + (int) Math.floor(x) + ", " + (int) Math.floor(y) + ", "
                + (int) Math.floor(z) + ")";
    }
}
