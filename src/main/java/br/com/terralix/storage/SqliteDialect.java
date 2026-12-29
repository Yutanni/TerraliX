package br.com.terralix.storage;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Banco em arquivo local. O driver já vem com o servidor Paper. */
public final class SqliteDialect implements SqlDialect {

    private static final List<Migration> MIGRATIONS = List.of(
            Migration.fromResource(1, "esquema inicial", "/db/sqlite/V001__esquema_inicial.sql"),
            Migration.fromResource(2, "gerenciamento", "/db/sqlite/V002__gerenciamento.sql"),
            Migration.fromResource(3, "teleporte e convívio", "/db/sqlite/V003__teleporte_e_convivio.sql"),
            Migration.fromResource(4, "contratos de aluguel", "/db/sqlite/V004__contratos_de_aluguel.sql"),
            Migration.fromResource(5, "imobiliária", "/db/sqlite/V005__imobiliaria.sql"),
            Migration.fromResource(6, "imobiliária sem corretores", "/db/sqlite/V006__imobiliaria_sem_corretores.sql"),
            Migration.fromResource(7, "regras e saldo", "/db/sqlite/V007__regras_e_saldo.sql"),
            Migration.fromResource(8, "cofre e importação", "/db/sqlite/V008__cofre_e_importacao.sql"),
            Migration.fromResource(9, "entregas reservadas", "/db/sqlite/V009__entregas_reservadas.sql"));

    private final Path file;

    public SqliteDialect(Path file) {
        this.file = file;
    }

    @Override
    public Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA foreign_keys = ON");
            // WAL + FULL: uma transação confirmada sobrevive até a uma queda de energia.
            statement.execute("PRAGMA journal_mode = WAL");
            statement.execute("PRAGMA synchronous = FULL");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    @Override
    public List<Migration> migrations() {
        return MIGRATIONS;
    }

    @Override
    public void backup(Connection connection, Path target) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("VACUUM INTO ?")) {
            statement.setString(1, target.toAbsolutePath().toString());
            statement.execute();
        }
    }

    @Override
    public long sizeInBytes(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT page_count * page_size FROM pragma_page_count(), pragma_page_size()")) {
            return result.next() ? result.getLong(1) : 0;
        }
    }
}
