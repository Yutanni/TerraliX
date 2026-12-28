package br.com.terralix.social.visit;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.players.PlayerCache;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** O livro de visitantes, os favoritos e as notas: tudo o que diz se um terreno é popular. */
public final class VisitBook {

    public static final String MODULE = "visitas";

    /** @param comment vazio se a pessoa só deu a nota */
    public record Rating(UUID player, int stars, String comment, Instant when) {
    }

    private final Map<Long, ClaimStats> stats = new HashMap<>();
    private final Context context;
    private final PlayerCache<Set<Long>> favorites;

    public VisitBook(Context context) {
        this.context = context;
        this.favorites = new PlayerCache<>(context.plugin(), player -> context.database().query(connection ->
                new HashSet<>(Sql.list(connection, "SELECT claim_id FROM player_favorites WHERE player_uuid = ? "
                        + "ORDER BY created_at", row -> row.getLong(1), player))), context.tasks().main());
    }

    void start() {
        favorites.start();
        context.logFailure(context.read(VisitBook::loadStats).thenAccept(stats::putAll),
                "Falha ao ler as visitas dos terrenos.");
    }

    void stop() {
        favorites.stop();
        stats.clear();
    }

    private static Map<Long, ClaimStats> loadStats(Connection connection) throws SQLException {
        Map<Long, ClaimStats> loaded = new HashMap<>();
        Sql.list(connection, STATS + " GROUP BY c.id", row -> loaded.put(row.getLong(1), stats(row)));
        return loaded;
    }

    private static final String STATS = """
            SELECT c.id,
                   (SELECT COUNT(*) FROM claim_visits v WHERE v.claim_id = c.id),
                   (SELECT COUNT(DISTINCT v.visitor_uuid) FROM claim_visits v WHERE v.claim_id = c.id),
                   (SELECT COUNT(*) FROM player_favorites f WHERE f.claim_id = c.id),
                   (SELECT COUNT(*) FROM claim_ratings r WHERE r.claim_id = c.id),
                   (SELECT COALESCE(SUM(r.stars), 0) FROM claim_ratings r WHERE r.claim_id = c.id)
            FROM claims c""";

    private static ClaimStats stats(ResultSet row) throws SQLException {
        return new ClaimStats(row.getInt(2), row.getInt(3), row.getInt(4), row.getInt(5), row.getInt(6));
    }

    public ClaimStats stats(Claim claim) {
        return stats.getOrDefault(claim.id(), ClaimStats.NONE);
    }

    /** Lê de novo os números de um terreno, dentro da transação que os mudou. */
    private static ClaimStats refreshed(Connection connection, long claim) throws SQLException {
        List<ClaimStats> found = Sql.list(connection, STATS + " WHERE c.id = ?", VisitBook::stats, claim);
        return found.isEmpty() ? ClaimStats.NONE : found.getFirst();
    }

    /** Grava uma visita e conta a atividade do dono e de quem visitou. */
    void add(Visit visit) {
        record Added(ClaimStats stats, boolean first) {
        }
        context.logFailure(context.write(connection -> {
            boolean first = Sql.number(connection, "SELECT COUNT(*) FROM claim_visits WHERE claim_id = ? AND visitor_uuid = ?",
                    visit.claim(), visit.visitor()) == 0;
            // O terreno pode ter sido excluído enquanto a pessoa estava nele.
            Sql.update(connection, "INSERT INTO claim_visits (claim_id, visitor_uuid, entered_at, left_at) "
                            + "SELECT id, ?, ?, ? FROM claims WHERE id = ?", visit.visitor(), visit.enteredAt().toEpochMilli(),
                    visit.leftAt().toEpochMilli(), visit.claim());
            return new Added(refreshed(connection, visit.claim()), first);
        }).thenAccept(added -> context.claims().byId(visit.claim()).ifPresent(claim -> {
            stats.put(claim.id(), added.stats());
            if (added.first()) {
                context.activities().record(Activity.VISITOR_RECEIVED, claim.owner(), visit.visitor());
                context.activities().record(Activity.NEW_CLAIM_VISITED, visit.visitor(), claim.owner());
            }
        })), "Uma visita se perdeu.");
    }

    /** Visitantes de um terreno, do mais recente para o mais antigo. */
    public CompletableFuture<List<GuestRecord>> guests(Claim claim, int limit, int skip) {
        return context.read(connection -> Sql.list(connection, "SELECT visitor_uuid, COUNT(*), MAX(entered_at), "
                        + "SUM(left_at - entered_at) FROM claim_visits WHERE claim_id = ? GROUP BY visitor_uuid "
                        + "ORDER BY MAX(entered_at) DESC LIMIT ? OFFSET ?", row -> new GuestRecord(
                        UUID.fromString(row.getString(1)), row.getInt(2), Instant.ofEpochMilli(row.getLong(3)),
                        Duration.ofMillis(row.getLong(4))), claim.id(), limit, skip));
    }

    // Favoritos

    public boolean isLoaded(UUID player) {
        return favorites.get(player).isPresent();
    }

    /** Os que ainda existem. */
    public List<Claim> favorites(UUID player) {
        return favorites.get(player).orElse(Set.of()).stream().flatMap(id -> context.claims().byId(id).stream())
                .sorted(Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    public boolean isFavorite(UUID player, Claim claim) {
        return favorites.get(player).orElse(Set.of()).contains(claim.id());
    }

    public CompletableFuture<Void> setFavorite(UUID player, Claim claim, boolean favorite) {
        return context.write(connection -> {
            if (favorite) {
                Sql.update(connection, "INSERT OR IGNORE INTO player_favorites (player_uuid, claim_id, created_at) "
                        + "VALUES (?, ?, ?)", player, claim.id(), System.currentTimeMillis());
            } else {
                Sql.update(connection, "DELETE FROM player_favorites WHERE player_uuid = ? AND claim_id = ?", player, claim.id());
            }
            return refreshed(connection, claim.id());
        }).thenAccept(changed -> {
            stats.put(claim.id(), changed);
            favorites.update(player, ids -> {
                Set<Long> updated = new HashSet<>(ids);
                if (favorite) {
                    updated.add(claim.id());
                } else {
                    updated.remove(claim.id());
                }
                return updated;
            });
        });
    }

    // Avaliações

    /** @return vazio se a pessoa nunca visitou o terreno; se não, se é a primeira nota dela aqui */
    public CompletableFuture<Optional<Boolean>> rate(UUID player, Claim claim, int stars, String comment) {
        record Rated(ClaimStats stats, boolean first) {
        }
        return context.write(connection -> {
            if (Sql.number(connection, "SELECT COUNT(*) FROM claim_visits WHERE claim_id = ? AND visitor_uuid = ?",
                    claim.id(), player) == 0) {
                return Optional.<Rated>empty();
            }
            boolean first = Sql.number(connection, "SELECT COUNT(*) FROM claim_ratings WHERE claim_id = ? AND player_uuid = ?",
                    claim.id(), player) == 0;
            Sql.update(connection, "INSERT INTO claim_ratings (claim_id, player_uuid, stars, comment, created_at) "
                    + "VALUES (?, ?, ?, ?, ?) ON CONFLICT (claim_id, player_uuid) DO UPDATE SET stars = excluded.stars, "
                    + "comment = excluded.comment, created_at = excluded.created_at", claim.id(), player, stars, comment,
                    System.currentTimeMillis());
            return Optional.of(new Rated(refreshed(connection, claim.id()), first));
        }).thenApply(rated -> {
            rated.ifPresent(r -> stats.put(claim.id(), r.stats()));
            return rated.map(Rated::first);
        });
    }

    public CompletableFuture<List<Rating>> ratings(Claim claim, int limit) {
        return context.read(connection -> Sql.list(connection, "SELECT player_uuid, stars, comment, created_at "
                + "FROM claim_ratings WHERE claim_id = ? ORDER BY created_at DESC LIMIT ?", row -> new Rating(
                UUID.fromString(row.getString(1)), row.getInt(2), row.getString(3), Instant.ofEpochMilli(row.getLong(4))),
                claim.id(), limit));
    }
}
