package br.com.terralix.claims;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.PermissionRules;
import br.com.terralix.permissions.RuleSubject;
import br.com.terralix.permissions.invite.InviteRepository;
import br.com.terralix.permissions.member.MemberRepository;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import br.com.terralix.storage.SqlWork;
import br.com.terralix.utils.Place;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/** Grava a tabela {@code claims} e lê os terrenos por inteiro. */
public final class ClaimRepository {

    private final Database database;

    public ClaimRepository(Database database) {
        this.database = database;
    }

    /** Todos os terrenos em uso, com membros, regras e subdivisões. */
    public CompletableFuture<List<Claim>> loadAll() {
        return database.query(connection -> load(connection, "abandoned_at IS NULL"));
    }

    /** Terrenos abandonados que ainda podem ser restaurados, do mais recente para o mais antigo. */
    public CompletableFuture<List<Claim>> loadAbandoned() {
        return database.query(connection -> load(connection, "abandoned_at IS NOT NULL"));
    }

    private static List<Claim> load(Connection connection, String condition) throws SQLException {
        String ids = "claim_id IN (SELECT id FROM claims WHERE " + condition + ")";
        Map<Long, Map<UUID, ClaimRole>> members = new HashMap<>();
        Map<Long, PermissionRules> claimRules = new HashMap<>();
        Map<Long, PermissionRules> subdivisionRules = new HashMap<>();
        Map<Long, List<Subdivision>> subdivisions = new HashMap<>();
        Map<Long, VisitRules> lists = new HashMap<>();
        Map<Long, Map<ClaimFlag, Boolean>> flags = new HashMap<>();
        List<Claim> claims = new ArrayList<>();
        try (Statement statement = connection.createStatement()) {
            try (ResultSet row = statement.executeQuery(
                    "SELECT claim_id, player_uuid, role FROM claim_members WHERE " + ids)) {
                while (row.next()) {
                    members.computeIfAbsent(row.getLong("claim_id"), id -> new HashMap<>())
                            .put(UUID.fromString(row.getString("player_uuid")), ClaimRole.valueOf(row.getString("role")));
                }
            }
            try (ResultSet row = statement.executeQuery("SELECT claim_id, COALESCE(subdivision_id, 0) AS subdivision, "
                    + "subject_type, subject, permission, allowed FROM claim_permissions WHERE " + ids)) {
                while (row.next()) {
                    String subject = row.getString("subject");
                    RuleSubject target = row.getString("subject_type").equals("ROLE")
                            ? new RuleSubject.Role(ClaimRole.valueOf(subject))
                            : new RuleSubject.Player(UUID.fromString(subject));
                    List<ClaimAction> action = List.of(ClaimAction.valueOf(row.getString("permission")));
                    boolean allowed = row.getInt("allowed") == 1;
                    long subdivision = row.getLong("subdivision");
                    if (subdivision == 0) {
                        claimRules.merge(row.getLong("claim_id"), PermissionRules.NONE.with(target, action, allowed),
                                (rules, ignored) -> rules.with(target, action, allowed));
                    } else {
                        subdivisionRules.merge(subdivision, PermissionRules.NONE.with(target, action, allowed),
                                (rules, ignored) -> rules.with(target, action, allowed));
                    }
                }
            }
            try (ResultSet row = statement.executeQuery("SELECT id, claim_id, name, min_x, min_y, min_z, max_x, max_y, "
                    + "max_z, restricted, EXISTS (SELECT 1 FROM rental_contracts r WHERE r.subdivision_id = claim_subdivisions.id "
                    + "AND r.status IN ('ACTIVE', 'PAYMENT_DUE', 'DEFAULTED', 'CLOSING')) AS leased FROM claim_subdivisions WHERE " + ids + " ORDER BY id")) {
                while (row.next()) {
                    long id = row.getLong("id");
                    subdivisions.computeIfAbsent(row.getLong("claim_id"), claim -> new ArrayList<>())
                            .add(new Subdivision(id, row.getString("name"),
                                    new Subdivision.Box(row.getInt("min_x"), row.getInt("min_y"), row.getInt("min_z"),
                                            row.getInt("max_x"), row.getInt("max_y"), row.getInt("max_z")),
                                    row.getInt("restricted") == 1, row.getInt("leased") == 1,
                                    subdivisionRules.getOrDefault(id, PermissionRules.NONE)));
                }
            }
            try (ResultSet row = statement.executeQuery(
                    "SELECT claim_id, player_uuid, kind FROM claim_access_list WHERE " + ids)) {
                while (row.next()) {
                    VisitRules rules = lists.getOrDefault(row.getLong("claim_id"), VisitRules.CLOSED);
                    UUID player = UUID.fromString(row.getString("player_uuid"));
                    lists.put(row.getLong("claim_id"),
                            row.getString("kind").equals("BLOCKED") ? rules.withBlocked(player) : rules.withGuest(player));
                }
            }
            try (ResultSet row = statement.executeQuery("SELECT claim_id, flag, enabled FROM claim_flags WHERE " + ids)) {
                while (row.next()) {
                    flags.computeIfAbsent(row.getLong("claim_id"), id -> new EnumMap<>(ClaimFlag.class))
                            .put(ClaimFlag.valueOf(row.getString("flag")), row.getInt("enabled") == 1);
                }
            }
            try (ResultSet row = statement.executeQuery("SELECT id, owner_uuid, world_uuid, min_x, min_z, max_x, max_z, "
                    + "name, description, created_at, level, access, category, welcome_message, entry_x, entry_y, entry_z, "
                    + "entry_yaw, entry_pitch, extra_area, extra_members, extra_subdivisions, color FROM claims WHERE " + condition
                    + " ORDER BY abandoned_at DESC, id")) {
                while (row.next()) {
                    long id = row.getLong("id");
                    ClaimArea area = new ClaimArea(UUID.fromString(row.getString("world_uuid")),
                            row.getInt("min_x"), row.getInt("min_z"), row.getInt("max_x"), row.getInt("max_z"));
                    claims.add(new Claim(id, UUID.fromString(row.getString("owner_uuid")), area,
                            row.getString("name"), row.getString("description"),
                            Instant.ofEpochMilli(row.getLong("created_at")), row.getInt("level"),
                            members.getOrDefault(id, Map.of()), claimRules.getOrDefault(id, PermissionRules.NONE),
                            subdivisions.getOrDefault(id, List.of()),
                            visiting(row, area.world(), lists.getOrDefault(id, VisitRules.CLOSED)),
                            new Extras(row.getInt("extra_area"), row.getInt("extra_members"),
                                    row.getInt("extra_subdivisions")), row.getString("color"),
                            flags.getOrDefault(id, Map.of())));
                }
            }
        }
        return claims;
    }

    private static VisitRules visiting(ResultSet row, UUID world, VisitRules lists) throws SQLException {
        String category = row.getString("category");
        double x = row.getDouble("entry_x");
        Place entry = row.wasNull() ? null : new Place(world, x, row.getDouble("entry_y"), row.getDouble("entry_z"),
                row.getFloat("entry_yaw"), row.getFloat("entry_pitch"));
        return new VisitRules(VisitRules.Mode.valueOf(row.getString("access")),
                category == null ? null : VisitRules.Category.valueOf(category),
                row.getString("welcome_message"), entry, lists.blocked(), lists.guests());
    }

    public CompletableFuture<Claim> insert(UUID owner, ClaimArea area, String name) {
        return database.transaction(connection -> {
            long now = System.currentTimeMillis();
            long id;
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO claims (owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name,
                                        created_at, last_activity_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, owner.toString());
                statement.setString(2, area.world().toString());
                statement.setInt(3, area.minX());
                statement.setInt(4, area.minZ());
                statement.setInt(5, area.maxX());
                statement.setInt(6, area.maxZ());
                statement.setString(7, name);
                statement.setLong(8, now);
                statement.setLong(9, now);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("O banco não informou o id do terreno criado");
                    }
                    id = keys.getLong(1);
                }
            }
            Claim claim = new Claim(id, owner, area, name, "", Instant.ofEpochMilli(now));
            log(connection, claim, owner, "CLAIM_CREATED");
            return claim;
        });
    }

    /** O registro guarda dono e limites, para que a administração saiba o que foi apagado. */
    public CompletableFuture<Void> delete(Claim claim, UUID actor) {
        return database.transaction(connection -> {
            emptyVault(connection, claim.id());
            update(connection, "DELETE FROM claims WHERE id = ?", claim.id());
            return log(connection, claim, actor, "CLAIM_DELETED");
        });
    }

    public CompletableFuture<Void> updateName(long id, String name, UUID actor) {
        return database.transaction(connection -> {
            update(connection, "UPDATE claims SET name = ? WHERE id = ?", name, id);
            return log(connection, id, actor, "CLAIM_RENAMED", name);
        });
    }

    public CompletableFuture<Void> updateDescription(long id, String description, UUID actor) {
        return database.transaction(connection -> {
            update(connection, "UPDATE claims SET description = ? WHERE id = ?", description, id);
            return log(connection, id, actor, "CLAIM_DESCRIBED", description);
        });
    }

    public CompletableFuture<Void> updateArea(Claim claim, ClaimArea area, UUID actor) {
        return database.transaction(connection -> {
            update(connection, "UPDATE claims SET min_x = ?, min_z = ?, max_x = ?, max_z = ? WHERE id = ?",
                    area.minX(), area.minZ(), area.maxX(), area.maxZ(), claim.id());
            return log(connection, claim.id(), actor, "CLAIM_RESIZED",
                    "antes: " + describe(claim.area()) + "; depois: " + describe(area));
        });
    }

    public CompletableFuture<Void> updateExtras(long id, Extras extras, UUID actor) {
        return database.transaction(connection -> {
            update(connection, "UPDATE claims SET extra_area = ?, extra_members = ?, extra_subdivisions = ? WHERE id = ?",
                    extras.area(), extras.members(), extras.subdivisions(), id);
            return log(connection, id, actor, "CLAIM_EXTRAS", "blocos=" + extras.area() + "; membros=" + extras.members()
                    + "; subterrenos=" + extras.subdivisions());
        });
    }

    public CompletableFuture<Void> updateColor(long id, @Nullable String color, UUID actor) {
        return database.transaction(connection -> {
            Sql.update(connection, "UPDATE claims SET color = ? WHERE id = ?", color, id);
            return log(connection, id, actor, "CLAIM_PAINTED", color == null ? "padrao" : color);
        });
    }

    /** @param enabled {@code null} apaga a escolha do dono */
    public CompletableFuture<Void> updateFlag(long id, ClaimFlag flag, @Nullable Boolean enabled, UUID actor) {
        return database.transaction(connection -> {
            if (enabled == null) {
                Sql.update(connection, "DELETE FROM claim_flags WHERE claim_id = ? AND flag = ?", id, flag.name());
            } else {
                Sql.update(connection, "INSERT INTO claim_flags (claim_id, flag, enabled) VALUES (?, ?, ?) "
                        + "ON CONFLICT (claim_id, flag) DO UPDATE SET enabled = excluded.enabled", id, flag.name(),
                        enabled ? 1 : 0);
            }
            return log(connection, id, actor, "CLAIM_FLAG", flag.id() + "=" + (enabled == null ? "padrao" : enabled ? "sim" : "nao"));
        });
    }

    /** Terrenos a mais que cada jogador comprou. */
    public CompletableFuture<Map<UUID, Integer>> loadExtraClaims() {
        return database.query(connection -> {
            Map<UUID, Integer> extras = new HashMap<>();
            Sql.list(connection, "SELECT player_uuid, claims FROM player_extras",
                    row -> extras.put(UUID.fromString(row.getString(1)), row.getInt(2)));
            return extras;
        });
    }

    /** @return o novo total */
    public CompletableFuture<Integer> addExtraClaims(UUID player, int amount) {
        return database.transaction(connection -> {
            Sql.update(connection, "INSERT INTO player_extras (player_uuid, claims) VALUES (?, ?) "
                    + "ON CONFLICT (player_uuid) DO UPDATE SET claims = claims + excluded.claims", player, amount);
            AuditLog.insert(connection, new AuditLog.Entry(null, player, "CLAIMS_BOUGHT", null, "+" + amount));
            return (int) Sql.number(connection, "SELECT claims FROM player_extras WHERE player_uuid = ?", player);
        });
    }

    public CompletableFuture<Void> updateLevel(long id, int level, UUID actor) {
        return database.transaction(connection -> {
            update(connection, "UPDATE claims SET level = ? WHERE id = ?", level, id);
            return log(connection, id, actor, "CLAIM_LEVEL_UP", String.valueOf(level));
        });
    }

    /** Troca o proprietário e apaga o que o novo tinha como membro. */
    public CompletableFuture<Void> transfer(Claim claim, UUID newOwner, UUID actor) {
        return database.transaction(connection -> {
            changeOwner(connection, claim, newOwner, actor);
            MemberRepository.deletePlayer(connection, claim.id(), newOwner);
            return null;
        });
    }

    private static void changeOwner(Connection connection, Claim claim, UUID newOwner, UUID actor) throws SQLException {
        emptyVault(connection, claim.id());
        update(connection, "UPDATE claims SET owner_uuid = ?, name = ? WHERE id = ?", newOwner.toString(), claim.name(),
                claim.id());
        InviteRepository.cancelAll(connection, claim.id());
        log(connection, claim.id(), actor, "CLAIM_TRANSFERRED", "de " + claim.owner() + " para " + newOwner);
    }

    /** Como uma transferência, mas apaga também os membros, as regras dos jogadores e as listas de visita. */
    public <T> CompletableFuture<T> sell(Claim claim, UUID newOwner, UUID actor, SqlWork<T> alongside) {
        return database.transaction(connection -> {
            changeOwner(connection, claim, newOwner, actor);
            update(connection, "DELETE FROM claim_members WHERE claim_id = ?", claim.id());
            update(connection, "DELETE FROM claim_permissions WHERE claim_id = ? AND subject_type = 'PLAYER'", claim.id());
            update(connection, "DELETE FROM claim_access_list WHERE claim_id = ?", claim.id());
            update(connection, "UPDATE claims SET access = 'PRIVATE', welcome_message = NULL, last_activity_at = ? WHERE id = ?",
                    System.currentTimeMillis(), claim.id());
            // A inatividade do antigo dono não conta contra o novo.
            update(connection, "DELETE FROM claim_inactivity WHERE claim_id = ?", claim.id());
            return alongside.run(connection);
        });
    }

    /** Libera a área, mas guarda os dados do terreno. */
    public CompletableFuture<Void> abandon(Claim claim, UUID actor) {
        return database.transaction(connection -> {
            emptyVault(connection, claim.id());
            update(connection, "UPDATE claims SET abandoned_at = ? WHERE id = ?", System.currentTimeMillis(), claim.id());
            InviteRepository.cancelAll(connection, claim.id());
            return log(connection, claim, actor, "CLAIM_ABANDONED");
        });
    }

    /** Também grava o nome, que pode ter mudado para não repetir o de outro terreno do dono. */
    public CompletableFuture<Void> restore(Claim claim, UUID actor) {
        return database.transaction(connection -> {
            if (update(connection, "UPDATE claims SET abandoned_at = NULL, name = ?, last_activity_at = ? "
                    + "WHERE id = ? AND abandoned_at IS NOT NULL", claim.name(), System.currentTimeMillis(), claim.id()) == 0) {
                throw new SQLException("O terreno " + claim.id() + " não está mais entre os abandonados");
            }
            // A contagem de inatividade recomeça, ou ele voltaria a ser liberado logo em seguida.
            update(connection, "DELETE FROM claim_inactivity WHERE claim_id = ?", claim.id());
            return log(connection, claim, actor, "CLAIM_RESTORED");
        });
    }

    /** Apaga de vez os terrenos abandonados antes de {@code limit}. @return quantos eram */
    public CompletableFuture<Integer> purgeAbandoned(Instant limit) {
        return database.transaction(connection -> {
            update(connection, "INSERT INTO claim_logs (claim_id, action, details, created_at) "
                            + "SELECT id, 'CLAIM_PURGED', 'nome=' || name || '; dono=' || owner_uuid, ? "
                            + "FROM claims WHERE abandoned_at < ?",
                    System.currentTimeMillis(), limit.toEpochMilli());
            return update(connection, "DELETE FROM claims WHERE abandoned_at < ?", limit.toEpochMilli());
        });
    }

    /** Quem deixa de ser dono leva o que há no cofre. Precisa vir antes da troca de dono. */
    private static void emptyVault(Connection connection, long id) throws SQLException {
        update(connection, "INSERT INTO pending_payouts (player_uuid, amount, reason, created_at) "
                + "SELECT c.owner_uuid, v.balance, 'cofre de ' || c.name, ? FROM claim_vaults v JOIN claims c ON c.id = v.claim_id "
                + "WHERE c.id = ? AND v.balance > 0", System.currentTimeMillis(), id);
        update(connection, "DELETE FROM claim_vaults WHERE claim_id = ?", id);
    }

    private static int update(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            return statement.executeUpdate();
        }
    }

    private static @Nullable Void log(Connection connection, long id, UUID actor, String action, String details)
            throws SQLException {
        AuditLog.insert(connection, new AuditLog.Entry(id, actor, action, null, details));
        return null;
    }

    private static @Nullable Void log(Connection connection, Claim claim, UUID actor, String action)
            throws SQLException {
        return log(connection, claim.id(), actor, action, "nome=" + claim.name() + "; dono=" + claim.owner()
                + "; mundo=" + claim.area().world() + "; " + describe(claim.area()));
    }

    private static String describe(ClaimArea area) {
        return "x=" + area.minX() + ".." + area.maxX() + ", z=" + area.minZ() + ".." + area.maxZ();
    }
}
