package br.com.terralix.storage;

import java.sql.Connection;
import java.sql.SQLException;

final class Transactions {

    private Transactions() {
    }

    /** Confirma se {@code work} terminar; desfaz tudo se ele lançar qualquer erro. */
    static <T> T run(Connection connection, SqlWork<T> work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException | Error e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }
}
