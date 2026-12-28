package br.com.terralix.storage;

import java.sql.Connection;
import java.sql.SQLException;

/** Trabalho feito com a conexão do banco. A conexão não pode ser guardada nem fechada. */
@FunctionalInterface
public interface SqlWork<T> {

    T run(Connection connection) throws SQLException;
}
