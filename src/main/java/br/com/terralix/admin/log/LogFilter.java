package br.com.terralix.admin.log;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * O que procurar nos registros. Um campo nulo não filtra.
 *
 * @param near   centro da procura; só vale junto com {@code radius}
 * @param kinds  vazio procura todos
 */
public record LogFilter(@Nullable Long claim, @Nullable UUID player, Set<LogKind> kinds, @Nullable Instant since,
                        AuditLog.@Nullable Position near, int radius) {

    public static final LogFilter ALL = new LogFilter(null, null, Set.of(), null, null, 0);

    public LogFilter {
        kinds = Set.copyOf(kinds);
    }

    public LogFilter in(long newClaim) {
        return new LogFilter(newClaim, player, kinds, since, near, radius);
    }

    public LogFilter by(UUID newPlayer) {
        return new LogFilter(claim, newPlayer, kinds, since, near, radius);
    }

    public LogFilter of(Set<LogKind> newKinds) {
        return new LogFilter(claim, player, newKinds, since, near, radius);
    }

    public LogFilter since(Instant newSince) {
        return new LogFilter(claim, player, kinds, newSince, near, radius);
    }

    public LogFilter near(AuditLog.Position center, int newRadius) {
        return new LogFilter(claim, player, kinds, since, center, newRadius);
    }

    /** A condição SQL. Os valores entram em {@code values}, na ordem dos marcadores. */
    String condition(List<@Nullable Object> values) {
        List<String> conditions = new ArrayList<>(List.of("1 = 1"));
        if (claim != null) {
            conditions.add("claim_id = ?");
            values.add(claim);
        }
        if (player != null) {
            conditions.add("actor_uuid = ?");
            values.add(player);
        }
        if (!kinds.isEmpty()) {
            conditions.add("(" + kinds.stream().map(kind -> {
                if (kind == LogKind.MANAGEMENT) {
                    return "action NOT IN (" + Arrays.stream(LogKind.values()).filter(k -> k != LogKind.MANAGEMENT)
                            .map(k -> "'" + k.action() + "'").collect(Collectors.joining(", ")) + ")";
                }
                return "action = '" + kind.action() + "'";
            }).collect(Collectors.joining(" OR ")) + ")");
        }
        if (since != null) {
            conditions.add("created_at >= ?");
            values.add(since.toEpochMilli());
        }
        if (near != null) {
            conditions.add("world_uuid = ? AND x BETWEEN ? AND ? AND y BETWEEN ? AND ? AND z BETWEEN ? AND ?");
            values.addAll(List.of(near.world(), near.x() - radius, near.x() + radius, near.y() - radius,
                    near.y() + radius, near.z() - radius, near.z() + radius));
        }
        return String.join(" AND ", conditions);
    }
}
