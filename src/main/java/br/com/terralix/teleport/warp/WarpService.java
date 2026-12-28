package br.com.terralix.teleport.warp;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import br.com.terralix.teleport.home.HomeService;
import br.com.terralix.utils.Place;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.bukkit.Material;
import org.bukkit.permissions.Permissible;
import org.jspecify.annotations.Nullable;

/** Os warps ficam todos na memória. Só mudam depois que o banco confirma. */
public final class WarpService {

    private final Map<String, Warp> warps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Database database;
    private final Executor mainThread;

    public WarpService(Database database, Executor mainThread) {
        this.database = database;
        this.mainThread = mainThread;
    }

    /** Bloqueia até ler todos, como os terrenos. */
    void activate() {
        List<Warp> found = database.query(connection -> Sql.list(connection, "SELECT id, name, description, icon, "
                + "permission, cost, cooldown_seconds, world_uuid, x, y, z, yaw, pitch FROM warps", WarpService::read)).join();
        warps.clear();
        found.forEach(warp -> warps.put(warp.name(), warp));
    }

    void deactivate() {
        warps.clear();
    }

    /** Em ordem alfabética. */
    public List<Warp> all() {
        return List.copyOf(warps.values());
    }

    public List<Warp> openTo(Permissible player) {
        return warps.values().stream().filter(warp -> warp.isOpenTo(player)).toList();
    }

    public Optional<Warp> find(String name) {
        return Optional.ofNullable(warps.get(name));
    }

    /** @throws IllegalArgumentException se o nome não servir ou já existir */
    public CompletableFuture<Warp> create(String name, Place place, UUID actor) {
        if (!HomeService.isValidName(name) || warps.containsKey(name)) {
            throw new IllegalArgumentException("Nome recusado: " + name);
        }
        return database.transaction(connection -> {
            long id = Sql.insert(connection, "INSERT INTO warps (name, world_uuid, x, y, z, yaw, pitch, created_by, "
                            + "created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", name, place.world(), place.x(), place.y(),
                    place.z(), place.yaw(), place.pitch(), actor, System.currentTimeMillis());
            log(connection, actor, "WARP_CREATED", name);
            return new Warp(id, name, "", null, null, 0, Duration.ZERO, place);
        }).thenApplyAsync(warp -> {
            warps.put(name, warp);
            return warp;
        }, mainThread);
    }

    public CompletableFuture<Void> delete(Warp warp, UUID actor) {
        return database.transaction(connection -> {
            Sql.update(connection, "DELETE FROM warps WHERE id = ?", warp.id());
            log(connection, actor, "WARP_DELETED", warp.name());
            return (Void) null;
        }).thenRunAsync(() -> warps.remove(warp.name()), mainThread);
    }

    public CompletableFuture<Void> move(Warp warp, Place place, UUID actor) {
        return save(warp.withPlace(place), actor);
    }

    public CompletableFuture<Void> describe(Warp warp, String description, UUID actor) {
        return save(warp.withDescription(description), actor);
    }

    public CompletableFuture<Void> setIcon(Warp warp, Material icon, UUID actor) {
        return save(warp.withIcon(icon), actor);
    }

    public CompletableFuture<Void> setPermission(Warp warp, @Nullable String permission, UUID actor) {
        return save(warp.withPermission(permission), actor);
    }

    public CompletableFuture<Void> setCost(Warp warp, double cost, UUID actor) {
        return save(warp.withCost(cost), actor);
    }

    public CompletableFuture<Void> setCooldown(Warp warp, Duration cooldown, UUID actor) {
        return save(warp.withCooldown(cooldown), actor);
    }

    private CompletableFuture<Void> save(Warp warp, UUID actor) {
        return database.transaction(connection -> {
            Place place = warp.place();
            Sql.update(connection, "UPDATE warps SET description = ?, icon = ?, permission = ?, cost = ?, "
                            + "cooldown_seconds = ?, world_uuid = ?, x = ?, y = ?, z = ?, yaw = ?, pitch = ? WHERE id = ?",
                    warp.description(), warp.icon() == null ? null : warp.icon().name(), warp.permission(), warp.cost(),
                    warp.cooldown().toSeconds(), place.world(), place.x(), place.y(), place.z(), place.yaw(), place.pitch(),
                    warp.id());
            log(connection, actor, "WARP_CHANGED", warp.name());
            return (Void) null;
        }).thenRunAsync(() -> warps.computeIfPresent(warp.name(), (name, old) -> warp), mainThread);
    }

    private static void log(Connection connection, UUID actor, String action, String name) throws SQLException {
        AuditLog.insert(connection, new AuditLog.Entry(null, actor, action, null, name));
    }

    private static Warp read(ResultSet row) throws SQLException {
        String icon = row.getString("icon");
        return new Warp(row.getLong("id"), row.getString("name"), row.getString("description"),
                icon == null ? null : Material.matchMaterial(icon), row.getString("permission"), row.getDouble("cost"),
                Duration.ofSeconds(row.getLong("cooldown_seconds")),
                new Place(UUID.fromString(row.getString("world_uuid")), row.getDouble("x"), row.getDouble("y"),
                        row.getDouble("z"), row.getFloat("yaw"), row.getFloat("pitch")));
    }
}
