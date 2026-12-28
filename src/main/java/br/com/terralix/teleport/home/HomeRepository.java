package br.com.terralix.teleport.home;

import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Place;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/** Lê e grava as homes. */
public final class HomeRepository {

    private static final String COLUMNS = "SELECT h.id, h.owner_uuid, h.name, h.description, h.world_uuid, h.x, h.y, h.z, "
            + "h.yaw, h.pitch, h.is_primary, "
            + "(SELECT GROUP_CONCAT(s.player_uuid) FROM home_shares s WHERE s.home_id = h.id) AS shares FROM homes h ";

    private final Database database;

    public HomeRepository(Database database) {
        this.database = database;
    }

    CompletableFuture<List<Home>> ownedBy(UUID owner) {
        return database.query(connection -> Sql.list(connection, COLUMNS + "WHERE h.owner_uuid = ? ORDER BY h.name",
                HomeRepository::read, owner));
    }

    CompletableFuture<List<Home>> sharedWith(UUID player) {
        return database.query(connection -> Sql.list(connection, COLUMNS
                        + "WHERE h.id IN (SELECT home_id FROM home_shares WHERE player_uuid = ?) ORDER BY h.owner_uuid, h.name",
                HomeRepository::read, player));
    }

    /** A primeira home de um jogador vira a principal. */
    CompletableFuture<Home> insert(UUID owner, String name, Place place) {
        return database.transaction(connection -> {
            boolean first = Sql.number(connection, "SELECT COUNT(*) FROM homes WHERE owner_uuid = ?", owner) == 0;
            long id = Sql.insert(connection, "INSERT INTO homes (owner_uuid, name, world_uuid, x, y, z, yaw, pitch, "
                            + "is_primary, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", owner, name, place.world(),
                    place.x(), place.y(), place.z(), place.yaw(), place.pitch(), first ? 1 : 0, System.currentTimeMillis());
            return new Home(id, owner, name, "", place, first, Set.of());
        });
    }

    CompletableFuture<Void> move(long id, Place place) {
        return update("UPDATE homes SET world_uuid = ?, x = ?, y = ?, z = ?, yaw = ?, pitch = ? WHERE id = ?",
                place.world(), place.x(), place.y(), place.z(), place.yaw(), place.pitch(), id);
    }

    CompletableFuture<Void> rename(long id, String name) {
        return update("UPDATE homes SET name = ? WHERE id = ?", name, id);
    }

    CompletableFuture<Void> describe(long id, String description) {
        return update("UPDATE homes SET description = ? WHERE id = ?", description, id);
    }

    CompletableFuture<Void> delete(long id) {
        return update("DELETE FROM homes WHERE id = ?", id);
    }

    CompletableFuture<Void> setPrimary(UUID owner, long id) {
        return database.transaction(connection -> {
            Sql.update(connection, "UPDATE homes SET is_primary = 0 WHERE owner_uuid = ?", owner);
            Sql.update(connection, "UPDATE homes SET is_primary = 1 WHERE id = ?", id);
            return null;
        });
    }

    CompletableFuture<Void> share(long id, UUID player, boolean shared) {
        return shared
                ? update("INSERT OR IGNORE INTO home_shares (home_id, player_uuid) VALUES (?, ?)", id, player)
                : update("DELETE FROM home_shares WHERE home_id = ? AND player_uuid = ?", id, player);
    }

    CompletableFuture<Void> recordUse(long id, UUID player) {
        return update("INSERT INTO home_uses (home_id, player_uuid, used_at) VALUES (?, ?, ?)", id, player,
                System.currentTimeMillis());
    }

    /** As últimas idas às homes de {@code owner}, da mais nova para a mais antiga. */
    CompletableFuture<List<HomeUse>> uses(UUID owner, int limit) {
        return database.query(connection -> Sql.list(connection, "SELECT h.name, u.player_uuid, u.used_at FROM home_uses u "
                        + "JOIN homes h ON h.id = u.home_id WHERE h.owner_uuid = ? ORDER BY u.used_at DESC, u.id DESC LIMIT ?",
                row -> new HomeUse(row.getString(1), UUID.fromString(row.getString(2)),
                        Instant.ofEpochMilli(row.getLong(3))), owner, limit));
    }

    private CompletableFuture<Void> update(String sql, Object... values) {
        return database.transaction(connection -> {
            Sql.update(connection, sql, values);
            return null;
        });
    }

    private static Home read(ResultSet row) throws SQLException {
        String shares = row.getString("shares");
        Set<UUID> sharedWith = shares == null ? Set.of()
                : Arrays.stream(shares.split(",")).map(UUID::fromString).collect(Collectors.toSet());
        return new Home(row.getLong("id"), UUID.fromString(row.getString("owner_uuid")), row.getString("name"),
                row.getString("description"), new Place(UUID.fromString(row.getString("world_uuid")), row.getDouble("x"),
                row.getDouble("y"), row.getDouble("z"), row.getFloat("yaw"), row.getFloat("pitch")),
                row.getInt("is_primary") == 1, sharedWith);
    }
}
