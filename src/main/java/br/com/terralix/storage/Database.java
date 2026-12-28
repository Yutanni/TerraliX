package br.com.terralix.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Único ponto de acesso ao banco.
 *
 * <p>Tudo roda em uma thread própria, na ordem em que foi pedido. Assim o servidor nunca espera
 * o disco e duas gravações nunca competem. Os resultados chegam nessa thread: para mexer no
 * mundo ou em jogadores, continue com o executor de
 * {@link br.com.terralix.utils.Tasks#main()}.
 */
public final class Database implements AutoCloseable {

    private static final long CLOSE_TIMEOUT_SECONDS = 30;

    private final SqlDialect dialect;
    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("TerraliX-Banco").factory());

    /** Só é usada na thread do banco. */
    private Connection connection;
    private volatile int schemaVersion;

    private Database(SqlDialect dialect, Logger logger) {
        this.dialect = dialect;
        this.logger = logger;
    }

    /**
     * Conecta e atualiza a estrutura, bloqueando até terminar. Se houver dados e uma migração
     * pendente, antes grava uma cópia em {@code backupFolder}.
     *
     * @throws StorageException se o banco não puder ser usado
     */
    public static Database open(SqlDialect dialect, Path backupFolder, Logger logger) {
        Database database = new Database(dialect, logger);
        try {
            database.submit(() -> {
                database.connect(backupFolder);
                return null;
            }).join();
            return database;
        } catch (CompletionException e) {
            database.close();
            throw e.getCause() instanceof StorageException known
                    ? known
                    : new StorageException("Não foi possível abrir o banco de dados", e.getCause());
        }
    }

    /** Executa um trabalho em que cada comando é confirmado sozinho; indicado para leituras. */
    public <T> CompletableFuture<T> query(SqlWork<T> work) {
        return submit(() -> work.run(connection));
    }

    /** Executa um trabalho que entra inteiro no banco ou não entra. */
    public <T> CompletableFuture<T> transaction(SqlWork<T> work) {
        return submit(() -> Transactions.run(connection, work));
    }

    /** Grava uma cópia do banco. O arquivo só aparece com o nome final depois de completo. */
    public CompletableFuture<Path> backup(Path target) {
        return submit(() -> {
            writeBackup(target);
            return target;
        });
    }

    public CompletableFuture<Long> sizeInBytes() {
        return query(dialect::sizeInBytes);
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    /** Espera as gravações pendentes e fecha a conexão. Pode ser chamado mais de uma vez. */
    @Override
    public void close() {
        if (executor.isShutdown()) {
            return;
        }
        executor.execute(this::disconnect);
        executor.shutdown();
        try {
            if (!executor.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.severe("O banco de dados não terminou as gravações em " + CLOSE_TIMEOUT_SECONDS
                        + " segundos. As últimas alterações podem ter se perdido.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warning("O fechamento do banco de dados foi interrompido.");
        }
    }

    private void connect(Path backupFolder) throws SQLException, IOException {
        connection = dialect.connect();
        Migrator migrator = new Migrator(connection, dialect.migrations());
        int current = migrator.currentVersion();
        int latest = migrator.latestVersion();
        if (current > latest) {
            throw new StorageException("O banco está na estrutura " + current + ", mas esta versão do plugin só conhece a "
                    + latest + ". Use um TerraliX mais novo ou restaure um backup.");
        }
        if (current > 0 && current < latest) {
            Path copy = backupFolder.resolve("antes-da-estrutura-" + latest + "-" + System.currentTimeMillis() + ".db");
            writeBackup(copy);
            logger.info("Backup criado antes de atualizar o banco: " + copy.getFileName());
        }
        migrator.migrate(current);
        schemaVersion = latest;
    }

    private void writeBackup(Path target) throws SQLException, IOException {
        Files.createDirectories(target.getParent());
        Path partial = target.resolveSibling(target.getFileName() + ".parcial");
        Files.deleteIfExists(partial);
        try {
            dialect.backup(connection, partial);
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    private void disconnect() {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Erro ao fechar o banco de dados.", e);
        }
    }

    private <T> CompletableFuture<T> submit(Task<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    future.complete(task.run());
                } catch (Throwable t) {
                    future.completeExceptionally(t);
                }
            });
        } catch (RejectedExecutionException e) {
            future.completeExceptionally(new StorageException("O banco de dados já foi fechado", e));
        }
        return future;
    }

    @FunctionalInterface
    private interface Task<T> {
        T run() throws Exception;
    }
}
