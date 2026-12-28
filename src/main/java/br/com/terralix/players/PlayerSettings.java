package br.com.terralix.players;

import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.bukkit.plugin.Plugin;

/** Preferências de quem está no servidor e a lista de quem cada um bloqueou. */
public final class PlayerSettings {

    /** @param values só o que foi mudado */
    record Data(Map<String, String> values, Set<UUID> blocked) {

        Data {
            values = Map.copyOf(values);
            blocked = Set.copyOf(blocked);
        }

        Data with(String key, String value) {
            Map<String, String> changed = new HashMap<>(values);
            changed.put(key, value);
            return new Data(changed, blocked);
        }

        Data withBlocked(UUID other, boolean block) {
            Set<UUID> changed = new HashSet<>(blocked);
            if (block) {
                changed.add(other);
            } else {
                changed.remove(other);
            }
            return new Data(values, changed);
        }
    }

    /** Como uma preferência desligada fica no banco. */
    public static final String OFF = "nao";
    private static final String ON = "sim";

    private final Database database;
    private final Executor mainThread;
    private final PlayerCache<Data> cache;

    public PlayerSettings(Plugin plugin, Database database, Executor mainThread) {
        this.database = database;
        this.mainThread = mainThread;
        this.cache = new PlayerCache<>(plugin, this::load, mainThread);
    }

    void start() {
        cache.start();
    }

    void stop() {
        cache.stop();
    }

    private CompletableFuture<Data> load(UUID player) {
        return database.query(connection -> {
            Map<String, String> values = new HashMap<>();
            Sql.list(connection, "SELECT setting, value FROM player_settings WHERE player_uuid = ?",
                    row -> values.put(row.getString(1), row.getString(2)), player);
            return new Data(values, new HashSet<>(Sql.list(connection,
                    "SELECT blocked_uuid FROM player_blocks WHERE player_uuid = ?",
                    row -> UUID.fromString(row.getString(1)), player)));
        });
    }

    /** Enquanto os dados não chegam, vale o padrão, que é ligado. */
    public boolean isOn(UUID player, Preference preference) {
        return !get(player, preference.id()).equals(Optional.of(OFF));
    }

    public CompletableFuture<Void> set(UUID player, Preference preference, boolean on) {
        return set(player, preference.id(), on ? ON : OFF);
    }

    /** Um valor livre guardado para o jogador. */
    public Optional<String> get(UUID player, String key) {
        return cache.get(player).map(data -> data.values().get(key));
    }

    public CompletableFuture<Void> set(UUID player, String key, String value) {
        return database.transaction(connection -> {
            Sql.update(connection, "INSERT INTO player_settings (player_uuid, setting, value) VALUES (?, ?, ?) "
                    + "ON CONFLICT (player_uuid, setting) DO UPDATE SET value = excluded.value", player, key, value);
            return (Void) null;
        }).thenRunAsync(() -> cache.update(player, data -> data.with(key, value)), mainThread);
    }

    /** Se {@code player}, que está no servidor, bloqueou {@code other}. */
    public boolean hasBlocked(UUID player, UUID other) {
        return blockedBy(player).contains(other);
    }

    public Set<UUID> blockedBy(UUID player) {
        return cache.get(player).map(Data::blocked).orElse(Set.of());
    }

    public CompletableFuture<Void> setBlocked(UUID player, UUID other, boolean block) {
        return database.transaction(connection -> {
            Sql.update(connection, block
                    ? "INSERT OR IGNORE INTO player_blocks (player_uuid, blocked_uuid) VALUES (?, ?)"
                    : "DELETE FROM player_blocks WHERE player_uuid = ? AND blocked_uuid = ?", player, other);
            return (Void) null;
        }).thenRunAsync(() -> cache.update(player, data -> data.withBlocked(other, block)), mainThread);
    }
}
