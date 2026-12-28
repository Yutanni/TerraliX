package br.com.terralix.permissions.invite;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.member.MemberRepository;
import br.com.terralix.storage.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Leitura e gravação da tabela {@code claim_invites}. */
public final class InviteRepository {

    private static final String COLUMNS =
            "SELECT id, claim_id, player_uuid, invited_by, role, status, created_at, expires_at FROM claim_invites ";

    private final Database database;

    public InviteRepository(Database database) {
        this.database = database;
    }

    CompletableFuture<List<Invite>> loadPending() {
        return database.query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    COLUMNS + "WHERE status = 'PENDING' ORDER BY id")) {
                return read(statement);
            }
        });
    }

    /** Os últimos convites de um terreno, do mais novo para o mais antigo. */
    CompletableFuture<List<Invite>> history(long claim, int limit) {
        return database.query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    COLUMNS + "WHERE claim_id = ? ORDER BY id DESC LIMIT ?")) {
                statement.setLong(1, claim);
                statement.setInt(2, limit);
                return read(statement);
            }
        });
    }

    CompletableFuture<Invite> insert(long claim, UUID player, UUID invitedBy, ClaimRole role, Instant now,
                                     Instant expiresAt) {
        return database.transaction(connection -> {
            // Um convite vencido que ainda não foi encerrado não pode impedir o novo.
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE claim_invites SET status = 'EXPIRED', resolved_at = ?
                    WHERE claim_id = ? AND player_uuid = ? AND status = 'PENDING' AND expires_at <= ?""")) {
                statement.setLong(1, now.toEpochMilli());
                statement.setLong(2, claim);
                statement.setString(3, player.toString());
                statement.setLong(4, now.toEpochMilli());
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO claim_invites (claim_id, player_uuid, invited_by, role, created_at, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, claim);
                statement.setString(2, player.toString());
                statement.setString(3, invitedBy.toString());
                statement.setString(4, role.name());
                statement.setLong(5, now.toEpochMilli());
                statement.setLong(6, expiresAt.toEpochMilli());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("O banco não informou o id do convite criado");
                    }
                    AuditLog.insert(connection, new AuditLog.Entry(claim, invitedBy, "MEMBER_INVITED", null,
                            player + " como " + role));
                    return new Invite(keys.getLong(1), claim, player, invitedBy, role, Invite.Status.PENDING, now,
                            expiresAt);
                }
            }
        });
    }

    CompletableFuture<Void> accept(Invite invite) {
        return database.transaction(connection -> {
            if (!resolve(connection, invite.id(), Invite.Status.ACCEPTED)) {
                throw new SQLException("O convite " + invite.id() + " já tinha sido encerrado");
            }
            MemberRepository.saveMember(connection, invite.claim(), invite.player(), invite.role(), invite.invitedBy());
            AuditLog.insert(connection, new AuditLog.Entry(invite.claim(), invite.player(), "MEMBER_JOINED", null,
                    "como " + invite.role() + ", convite de " + invite.invitedBy()));
            return null;
        });
    }

    CompletableFuture<Void> resolve(List<Invite> invites, Invite.Status status) {
        return database.transaction(connection -> {
            for (Invite invite : invites) {
                resolve(connection, invite.id(), status);
            }
            return null;
        });
    }

    /** Cancela todos os convites em aberto de um terreno, em uma transação já aberta. */
    public static void cancelAll(Connection connection, long claim) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE claim_invites SET status = 'CANCELLED', resolved_at = ?
                WHERE claim_id = ? AND status = 'PENDING'""")) {
            statement.setLong(1, System.currentTimeMillis());
            statement.setLong(2, claim);
            statement.executeUpdate();
        }
    }

    /** @return falso se o convite já tinha uma resposta */
    private static boolean resolve(Connection connection, long id, Invite.Status status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE claim_invites SET status = ?, resolved_at = ? WHERE id = ? AND status = 'PENDING'")) {
            statement.setString(1, status.name());
            statement.setLong(2, System.currentTimeMillis());
            statement.setLong(3, id);
            return statement.executeUpdate() > 0;
        }
    }

    private static List<Invite> read(PreparedStatement statement) throws SQLException {
        List<Invite> invites = new ArrayList<>();
        try (ResultSet row = statement.executeQuery()) {
            while (row.next()) {
                invites.add(new Invite(row.getLong("id"), row.getLong("claim_id"),
                        UUID.fromString(row.getString("player_uuid")), UUID.fromString(row.getString("invited_by")),
                        ClaimRole.valueOf(row.getString("role")), Invite.Status.valueOf(row.getString("status")),
                        Instant.ofEpochMilli(row.getLong("created_at")),
                        Instant.ofEpochMilli(row.getLong("expires_at"))));
            }
        }
        return invites;
    }
}
