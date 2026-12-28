package br.com.terralix.admin.log;

import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Registro de blocos e entidades. O jogo gera muitas linhas por segundo, então elas se juntam na
 * memória e vão para o banco em lotes. Usado na thread principal.
 */
public final class BlockLog {

    public static final String MODULE = "registros";

    private static final int MAX_WAITING = 1_000;

    /** @param before e {@code after} no formato de {@code BlockData#getAsString()} */
    public record Change(long claim, @Nullable UUID actor, LogKind kind, AuditLog.Position position,
                         @Nullable String before, @Nullable String after, @Nullable String details, long when) {
    }

    private final List<Change> waiting = new ArrayList<>();
    private final Context context;

    public BlockLog(Context context) {
        this.context = context;
    }

    public void record(Change change) {
        waiting.add(change);
        if (waiting.size() >= MAX_WAITING) {
            flush();
        }
    }

    /** Manda para o banco o que está esperando. */
    public void flush() {
        if (waiting.isEmpty()) {
            return;
        }
        List<Change> batch = List.copyOf(waiting);
        waiting.clear();
        context.logFailure(context.database().transaction(connection -> {
            insert(connection, batch);
            return null;
        }), batch.size() + " registros de blocos se perderam.");
    }

    private static void insert(Connection connection, List<Change> batch) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO claim_logs (claim_id, actor_uuid, action, world_uuid, x, y, z, block_before, block_after,
                                        details, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            for (Change change : batch) {
                statement.setLong(1, change.claim());
                statement.setString(2, change.actor() == null ? null : change.actor().toString());
                statement.setString(3, change.kind().action());
                statement.setString(4, change.position().world().toString());
                statement.setInt(5, change.position().x());
                statement.setInt(6, change.position().y());
                statement.setInt(7, change.position().z());
                statement.setString(8, change.before());
                statement.setString(9, change.after());
                statement.setString(10, change.details());
                statement.setLong(11, change.when());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    /** Do mais novo para o mais antigo. O que ainda está na memória é gravado antes. */
    public CompletableFuture<List<LogEntry>> search(LogFilter filter, int limit, int skip) {
        flush();
        return context.read(connection -> {
            List<@Nullable Object> values = new ArrayList<>();
            String condition = filter.condition(values);
            values.add(limit);
            values.add(skip);
            return Sql.list(connection, "SELECT * FROM claim_logs WHERE " + condition
                    + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?", BlockLog::entry, values.toArray());
        });
    }

    /** Mudanças de blocos que um rollback ainda não desfez, da mais nova para a mais antiga. */
    public CompletableFuture<List<LogEntry>> changes(LogFilter filter, int limit) {
        Set<LogKind> kinds = filter.kinds().isEmpty() ? LogKind.BLOCKS
                : filter.kinds().stream().filter(LogKind.BLOCKS::contains).collect(Collectors.toSet());
        if (kinds.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        flush();
        return context.read(connection -> {
            List<@Nullable Object> values = new ArrayList<>();
            String condition = filter.of(kinds).condition(values);
            values.add(limit);
            return Sql.list(connection, "SELECT * FROM claim_logs WHERE rolled_back = 0 AND x IS NOT NULL AND "
                    + condition + " ORDER BY created_at DESC, id DESC LIMIT ?", BlockLog::entry, values.toArray());
        });
    }

    private static LogEntry entry(ResultSet row) throws SQLException {
        long claim = row.getLong("claim_id");
        Long claimId = row.wasNull() ? null : claim;
        String actor = row.getString("actor_uuid");
        int x = row.getInt("x");
        AuditLog.Position position = row.wasNull() ? null : new AuditLog.Position(
                UUID.fromString(row.getString("world_uuid")), x, row.getInt("y"), row.getInt("z"));
        return new LogEntry(row.getLong("id"), claimId, actor == null ? null : UUID.fromString(actor),
                row.getString("action"), position, row.getString("block_before"), row.getString("block_after"),
                row.getString("details"), Instant.ofEpochMilli(row.getLong("created_at")), row.getInt("rolled_back") == 1);
    }

    /** Apaga registros antigos de blocos. O que a administração e os donos fizeram fica para sempre. */
    void purge() {
        long limit = Instant.now().minus(context.settings().get().logs().keep()).toEpochMilli();
        String actions = Arrays.stream(LogKind.values()).filter(kind -> kind != LogKind.MANAGEMENT)
                .map(kind -> "'" + kind.action() + "'").collect(Collectors.joining(", "));
        context.logFailure(context.write(connection -> Sql.update(connection,
                "DELETE FROM claim_logs WHERE action IN (" + actions + ") AND created_at < ?", limit)),
                "Falha ao apagar registros antigos.");
    }
}
