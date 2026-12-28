package br.com.terralix.admin.log;

import br.com.terralix.storage.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.jspecify.annotations.Nullable;

/** Registros permanentes na tabela {@code claim_logs}. */
public final class AuditLog {

    /**
     * @param claimId terreno envolvido, se houver
     * @param actor   quem fez, ou {@code null} se foi o próprio plugin
     */
    public record Entry(@Nullable Long claimId, @Nullable UUID actor, String action, @Nullable Position position,
                        @Nullable String details) {
    }

    public record Position(UUID world, int x, int y, int z) {

        public static Position of(Location location) {
            return new Position(location.getWorld().getUID(),
                    location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }

    private final Database database;
    private final Logger logger;

    public AuditLog(Database database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    /** Grava sem fazer o chamador esperar. Uma falha vai para o console. */
    public void record(Entry entry) {
        database.transaction(connection -> {
            insert(connection, entry);
            return null;
        }).whenComplete((ignored, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Registro de auditoria perdido: " + entry, error);
            }
        });
    }

    /** Grava dentro de uma transação que já está aberta. */
    public static void insert(Connection connection, Entry entry) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO claim_logs (claim_id, actor_uuid, action, world_uuid, x, y, z, details, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            Position position = entry.position();
            statement.setObject(1, entry.claimId(), Types.BIGINT);
            statement.setString(2, entry.actor() == null ? null : entry.actor().toString());
            statement.setString(3, entry.action());
            statement.setString(4, position == null ? null : position.world().toString());
            statement.setObject(5, position == null ? null : position.x(), Types.INTEGER);
            statement.setObject(6, position == null ? null : position.y(), Types.INTEGER);
            statement.setObject(7, position == null ? null : position.z(), Types.INTEGER);
            statement.setString(8, entry.details());
            statement.setLong(9, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }
}
