package br.com.terralix.admin.log;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Uma linha de {@code claim_logs}, lida do banco. */
public record LogEntry(long id, @Nullable Long claim, @Nullable UUID actor, String action, AuditLog.@Nullable Position position,
                       @Nullable String before, @Nullable String after, @Nullable String details, Instant when,
                       boolean rolledBack) {

    public LogKind kind() {
        return LogKind.of(action);
    }
}
