package br.com.terralix.social.progress;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.players.PlayerCache;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jspecify.annotations.Nullable;

/**
 * A reputação de cada jogador: a soma dos pontos que ele ganhou ou perdeu. Serve só para títulos,
 * nunca para dar vantagem no jogo.
 */
public final class ReputationService {

    public static final String MODULE = "reputacao";

    /** De onde vêm os pontos. Os nomes vão para o banco. */
    public enum Source { RATING, RENTAL, TRADE, ACHIEVEMENT, STAFF }

    public record Entry(Source source, int points, @Nullable UUID givenBy, Instant when) {
    }

    private static final Map<Activity, Source> SOURCES = Map.of(
            Activity.RENT_PAID, Source.RENTAL,
            Activity.RENTAL_COMPLETED, Source.RENTAL,
            Activity.CLAIM_TRANSFERRED, Source.TRADE,
            Activity.ACHIEVEMENT_UNLOCKED, Source.ACHIEVEMENT);

    private final Context context;
    private final PlayerCache<Integer> totals;
    private final Activities.Listener listener = (activity, player, other) -> {
        Source source = SOURCES.get(activity);
        if (source != null) {
            reward(player, source, 1, other);
        }
    };

    public ReputationService(Context context) {
        this.context = context;
        this.totals = new PlayerCache<>(context.plugin(), this::load, context.tasks().main());
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(), () -> {
            totals.start();
            context.activities().listen(listener);
        }, () -> {
            context.activities().forget(listener);
            totals.stop();
        });
    }

    private CompletableFuture<Integer> load(UUID player) {
        return context.database().query(connection -> total(connection, player));
    }

    private static int total(Connection connection, UUID player) throws SQLException {
        return Math.toIntExact(Sql.number(connection,
                "SELECT COALESCE(SUM(points), 0) FROM player_reputation WHERE player_uuid = ?", player));
    }

    /** Os pontos de quem está no servidor, ou 0 enquanto eles não chegam do banco. */
    public int cached(UUID player) {
        return totals.get(player).orElse(0);
    }

    public CompletableFuture<Integer> total(UUID player) {
        return context.read(connection -> total(connection, player));
    }

    /**
     * Dá pontos por uma atividade. A mesma pessoa só ajuda outra uma vez por dia em cada tipo, e há um
     * limite diário: combinar com um amigo não rende nada.
     */
    private void reward(UUID player, Source source, int points, @Nullable UUID givenBy) {
        long dayAgo = Instant.now().minus(Duration.ofDays(1)).toEpochMilli();
        int limit = context.settings().get().social().dailyLimit();
        change(player, connection -> {
            boolean repeated = givenBy != null && Sql.number(connection, "SELECT COUNT(*) FROM player_reputation "
                    + "WHERE player_uuid = ? AND source = ? AND given_by = ? AND created_at > ?", player, source.name(),
                    givenBy, dayAgo) > 0;
            long today = Sql.number(connection, "SELECT COALESCE(SUM(points), 0) FROM player_reputation "
                    + "WHERE player_uuid = ? AND points > 0 AND created_at > ? AND source <> 'STAFF'", player, dayAgo);
            if (!repeated && (limit == 0 || today < limit)) {
                insert(connection, player, source.name(), points, givenBy);
            }
        });
    }

    /** A nota de um visitante. Uma nota nova do mesmo visitante toma o lugar da anterior. */
    public void rated(UUID owner, long claim, int stars, UUID visitor) {
        String source = Source.RATING + ":" + claim;
        change(owner, connection -> {
            Sql.update(connection, "DELETE FROM player_reputation WHERE player_uuid = ? AND source = ? AND given_by = ?",
                    owner, source, visitor);
            if (stars != 3) {
                insert(connection, owner, source, stars - 3, visitor);
            }
        });
    }

    /** Pontos dados ou tirados pela administração, por exemplo por um evento. */
    public CompletableFuture<Integer> adjust(UUID player, int points, UUID admin, String reason) {
        return change(player, connection -> {
            insert(connection, player, Source.STAFF.name(), points, admin);
            AuditLog.insert(connection, new AuditLog.Entry(null, admin, "REPUTATION_ADJUSTED", null,
                    player + ": " + points + (reason.isEmpty() ? "" : "; " + reason)));
        });
    }

    @FunctionalInterface
    private interface Change {

        void run(Connection connection) throws SQLException;
    }

    private CompletableFuture<Integer> change(UUID player, Change change) {
        CompletableFuture<Integer> changed = context.write(connection -> {
            change.run(connection);
            return total(connection, player);
        }).thenApply(total -> {
            totals.update(player, old -> total);
            return total;
        });
        context.logFailure(changed, "Falha ao gravar a reputação de " + player + ".");
        return changed;
    }

    private static void insert(Connection connection, UUID player, String source, int points, @Nullable UUID givenBy)
            throws SQLException {
        Sql.update(connection, "INSERT INTO player_reputation (player_uuid, source, points, given_by, created_at) "
                + "VALUES (?, ?, ?, ?, ?)", player, source, points, givenBy, System.currentTimeMillis());
    }

    public CompletableFuture<List<Entry>> history(UUID player, int limit) {
        return context.read(connection -> Sql.list(connection, "SELECT source, points, given_by, created_at "
                + "FROM player_reputation WHERE player_uuid = ? ORDER BY id DESC LIMIT ?", row -> {
                    String givenBy = row.getString(3);
                    return new Entry(Source.valueOf(row.getString(1).split(":", 2)[0]), row.getInt(2),
                            givenBy == null ? null : UUID.fromString(givenBy), Instant.ofEpochMilli(row.getLong(4)));
                }, player, limit));
    }

    /** O título, no formato MiniMessage do config.yml. */
    public Component title(int points) {
        return MiniMessage.miniMessage().deserialize(context.settings().get().social().title(points));
    }
}
