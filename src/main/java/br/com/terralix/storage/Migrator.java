package br.com.terralix.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Leva a estrutura do banco até a versão que o plugin espera. */
final class Migrator {

    private final Connection connection;
    private final List<Migration> migrations;

    Migrator(Connection connection, List<Migration> migrations) {
        this.connection = connection;
        this.migrations = migrations;
    }

    /** Versão atual do banco; 0 para um banco novo. */
    int currentVersion() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version    INTEGER PRIMARY KEY,
                        name       VARCHAR(100) NOT NULL,
                        applied_at BIGINT NOT NULL
                    )""");
            try (ResultSet result = statement.executeQuery("SELECT MAX(version) FROM schema_migrations")) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }

    int latestVersion() {
        return migrations.isEmpty() ? 0 : migrations.getLast().version();
    }

    /** Aplica o que falta. Cada migração entra inteira ou não entra. */
    void migrate(int currentVersion) throws SQLException {
        for (Migration migration : migrations) {
            if (migration.version() > currentVersion) {
                Transactions.run(connection, c -> {
                    apply(c, migration);
                    return null;
                });
            }
        }
    }

    private static void apply(Connection connection, Migration migration) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : migration.statements()) {
                statement.execute(sql);
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO schema_migrations (version, name, applied_at) VALUES (?, ?, ?)")) {
            insert.setInt(1, migration.version());
            insert.setString(2, migration.name());
            insert.setLong(3, System.currentTimeMillis());
            insert.executeUpdate();
        }
    }
}
