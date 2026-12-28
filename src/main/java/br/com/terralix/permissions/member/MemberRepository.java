package br.com.terralix.permissions.member;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.RuleSubject;
import br.com.terralix.storage.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/** Grava as tabelas {@code claim_members} e {@code claim_permissions}. */
public final class MemberRepository {

    private final Database database;

    public MemberRepository(Database database) {
        this.database = database;
    }

    CompletableFuture<Void> setRole(long claim, UUID player, ClaimRole role, UUID actor) {
        return database.transaction(connection -> {
            saveMember(connection, claim, player, role, actor);
            AuditLog.insert(connection, new AuditLog.Entry(claim, actor, "MEMBER_ROLE_CHANGED", null,
                    player + " = " + role));
            return null;
        });
    }

    CompletableFuture<Void> remove(long claim, UUID player, UUID actor) {
        return database.transaction(connection -> {
            deletePlayer(connection, claim, player);
            AuditLog.insert(connection, new AuditLog.Entry(claim, actor,
                    actor.equals(player) ? "MEMBER_LEFT" : "MEMBER_REMOVED", null, player.toString()));
            return null;
        });
    }

    /**
     * @param subdivision {@code null} para o terreno inteiro
     * @param allowed     {@code null} apaga as regras
     */
    CompletableFuture<Void> setRules(long claim, @Nullable Long subdivision, RuleSubject subject,
                                     Collection<ClaimAction> actions, @Nullable Boolean allowed, UUID actor) {
        String type = subject instanceof RuleSubject.Role ? "ROLE" : "PLAYER";
        String name = switch (subject) {
            case RuleSubject.Role role -> role.role().name();
            case RuleSubject.Player player -> player.id().toString();
        };
        return database.transaction(connection -> {
            for (ClaimAction action : actions) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        DELETE FROM claim_permissions
                        WHERE claim_id = ? AND COALESCE(subdivision_id, 0) = ? AND subject_type = ? AND subject = ?
                          AND permission = ?""")) {
                    statement.setLong(1, claim);
                    statement.setLong(2, subdivision == null ? 0 : subdivision);
                    statement.setString(3, type);
                    statement.setString(4, name);
                    statement.setString(5, action.name());
                    statement.executeUpdate();
                }
                if (allowed != null) {
                    try (PreparedStatement statement = connection.prepareStatement("""
                            INSERT INTO claim_permissions
                                (claim_id, subdivision_id, subject_type, subject, permission, allowed)
                            VALUES (?, ?, ?, ?, ?, ?)""")) {
                        statement.setLong(1, claim);
                        statement.setObject(2, subdivision, Types.BIGINT);
                        statement.setString(3, type);
                        statement.setString(4, name);
                        statement.setString(5, action.name());
                        statement.setInt(6, allowed ? 1 : 0);
                        statement.executeUpdate();
                    }
                }
            }
            AuditLog.insert(connection, new AuditLog.Entry(claim, actor, "PERMISSION_CHANGED", null,
                    (subdivision == null ? "" : "subterreno " + subdivision + "; ") + name + "; " + actions + " = "
                            + (allowed == null ? "padrão" : allowed ? "permitir" : "negar")));
            return null;
        });
    }

    /** Grava um membro dentro de uma transação que já está aberta. */
    public static void saveMember(Connection connection, long claim, UUID player, ClaimRole role, UUID actor)
            throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE claim_members SET role = ? WHERE claim_id = ? AND player_uuid = ?")) {
            update.setString(1, role.name());
            update.setLong(2, claim);
            update.setString(3, player.toString());
            if (update.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO claim_members (claim_id, player_uuid, role, added_by, added_at) VALUES (?, ?, ?, ?, ?)")) {
            insert.setLong(1, claim);
            insert.setString(2, player.toString());
            insert.setString(3, role.name());
            insert.setString(4, actor.toString());
            insert.setLong(5, System.currentTimeMillis());
            insert.executeUpdate();
        }
    }

    /** Apaga o cargo e as regras individuais de um jogador, em uma transação já aberta. */
    public static void deletePlayer(Connection connection, long claim, UUID player) throws SQLException {
        for (String sql : new String[] {
            "DELETE FROM claim_members WHERE claim_id = ? AND player_uuid = ?",
            "DELETE FROM claim_permissions WHERE claim_id = ? AND subject_type = 'PLAYER' AND subject = ?"}) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setLong(1, claim);
                statement.setString(2, player.toString());
                statement.executeUpdate();
            }
        }
    }
}
