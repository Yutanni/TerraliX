package br.com.terralix.teleport.back;

import br.com.terralix.config.Settings;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.utils.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * O lugar para onde {@code /back} leva: o de antes do último teleporte ou o da última morte. Fica
 * gravado quando o jogador sai.
 */
public final class BackService implements Listener {

    private static final String KEY = "back";
    /** Outros plugins usam teleportes curtos para ajustar a posição; eles não contam. */
    private static final double MIN_DISTANCE_SQUARED = 10 * 10;

    private final Map<UUID, Place> places = new HashMap<>();
    private final PlayerSettings players;
    private final Supplier<Settings> settings;
    private final Logger logger;

    public BackService(PlayerSettings players, Supplier<Settings> settings, Logger logger) {
        this.players = players;
        this.settings = settings;
        this.logger = logger;
    }

    public Optional<Place> placeOf(Player player) {
        Place place = places.get(player.getUniqueId());
        return place != null
                ? Optional.of(place) : players.get(player.getUniqueId(), KEY).flatMap(BackService::parse);
    }

    /** Grava o que ainda não foi gravado. */
    public void close() {
        places.forEach(this::save);
        places.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        boolean fromCommand = event.getCause() == PlayerTeleportEvent.TeleportCause.COMMAND;
        if (fromCommand && settings.get().teleport().backOnTeleport()
                || event.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN
                && settings.get().teleport().backOnOtherPlugins()) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (!from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) >= MIN_DISTANCE_SQUARED) {
                places.put(event.getPlayer().getUniqueId(), Place.of(from));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDeath(PlayerDeathEvent event) {
        if (settings.get().teleport().backOnDeath()) {
            places.put(event.getPlayer().getUniqueId(), Place.of(event.getPlayer().getLocation()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        Place place = places.remove(event.getPlayer().getUniqueId());
        if (place != null) {
            save(event.getPlayer().getUniqueId(), place);
        }
    }

    private void save(UUID player, Place place) {
        String value = String.join(" ", place.world().toString(), String.valueOf(place.x()), String.valueOf(place.y()),
                String.valueOf(place.z()), String.valueOf(place.yaw()), String.valueOf(place.pitch()));
        players.set(player, KEY, value).whenComplete((ignored, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "O lugar do /back de " + player + " não foi gravado.", error);
            }
        });
    }

    private static Optional<Place> parse(String value) {
        String[] parts = value.split(" ");
        try {
            return Optional.of(new Place(UUID.fromString(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]), Double.parseDouble(parts[3]), Float.parseFloat(parts[4]),
                    Float.parseFloat(parts[5])));
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            return Optional.empty();
        }
    }
}
