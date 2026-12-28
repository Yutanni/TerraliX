package br.com.terralix.storage;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * O que muda de um banco para outro. Suportar MySQL significa escrever outra implementação e
 * os scripts dela em {@code db/mysql}; o restante do plugin só conhece {@link Database}.
 */
public interface SqlDialect {

    /** Abre uma conexão pronta para uso. */
    Connection connect() throws SQLException;

    /** Migrações deste banco, em ordem crescente de versão. */
    List<Migration> migrations();

    /** Grava uma cópia completa e consistente do banco em {@code target}, que ainda não existe. */
    void backup(Connection connection, Path target) throws SQLException;

    /** Tamanho atual do banco. */
    long sizeInBytes(Connection connection) throws SQLException;
}
