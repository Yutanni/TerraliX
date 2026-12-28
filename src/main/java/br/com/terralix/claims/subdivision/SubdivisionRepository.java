package br.com.terralix.claims.subdivision;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.storage.Database;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Gravação da tabela {@code claim_subdivisions}. A leitura fica com a do terreno. */
public final class SubdivisionRepository {

    private final Database database;

    public SubdivisionRepository(Database database) {
        this.database = database;
    }

    /** @return o id da subdivisão */
    CompletableFuture<Long> insert(long claim, String name, Subdivision.Box box, UUID actor) {
        return database.transaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO claim_subdivisions
                        (claim_id, name, min_x, min_y, min_z, max_x, max_y, max_z, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, claim);
                statement.setString(2, name);
                statement.setInt(3, box.minX());
                statement.setInt(4, box.minY());
                statement.setInt(5, box.minZ());
                statement.setInt(6, box.maxX());
                statement.setInt(7, box.maxY());
                statement.setInt(8, box.maxZ());
                statement.setLong(9, System.currentTimeMillis());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("O banco não informou o id da subdivisão criada");
                    }
                    AuditLog.insert(connection, new AuditLog.Entry(claim, actor, "SUBDIVISION_CREATED", null,
                            name + "; " + box));
                    return keys.getLong(1);
                }
            }
        });
    }

    CompletableFuture<Void> delete(long claim, Subdivision subdivision, UUID actor) {
        return update("DELETE FROM claim_subdivisions WHERE id = ?", claim, actor, "SUBDIVISION_DELETED",
                subdivision.name() + "; " + subdivision.box(), subdivision.id());
    }

    CompletableFuture<Void> rename(long claim, Subdivision subdivision, String name, UUID actor) {
        return update("UPDATE claim_subdivisions SET name = ? WHERE id = ?", claim, actor, "SUBDIVISION_RENAMED",
                subdivision.name() + " para " + name, name, subdivision.id());
    }

    CompletableFuture<Void> setHeight(long claim, Subdivision subdivision, int minY, int maxY, UUID actor) {
        return update("UPDATE claim_subdivisions SET min_y = ?, max_y = ? WHERE id = ?", claim, actor,
                "SUBDIVISION_RESIZED", subdivision.name() + "; y=" + minY + ".." + maxY, minY, maxY, subdivision.id());
    }

    CompletableFuture<Void> setRestricted(long claim, Subdivision subdivision, boolean restricted, UUID actor) {
        return update("UPDATE claim_subdivisions SET restricted = ? WHERE id = ?", claim, actor,
                "SUBDIVISION_RESTRICTED", subdivision.name() + " = " + restricted, restricted ? 1 : 0, subdivision.id());
    }

    private CompletableFuture<Void> update(String sql, long claim, UUID actor, String action, String details,
                                           Object... values) {
        return database.transaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) {
                    statement.setObject(i + 1, values[i]);
                }
                statement.executeUpdate();
            }
            AuditLog.insert(connection, new AuditLog.Entry(claim, actor, action, null, details));
            return null;
        });
    }
}
