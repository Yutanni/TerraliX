package br.com.terralix.economy;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;

/**
 * Faz cada linha de uma tabela sair do banco para o jogo uma vez só. A linha é reservada antes da entrega
 * e só some depois dela. Se o servidor cair no meio, não dá para saber se a entrega aconteceu: a linha
 * espera a administração, em vez de ser entregue de novo.
 *
 * <p>A tabela tem as colunas {@code id}, {@code player_uuid} e {@code state}. Usado na thread principal.
 */
public final class Handover {

    static final String PAYOUTS = "pending_payouts";
    public static final String ITEMS = "rental_storage";

    /** O que já começou a ser entregue e cujo resultado ainda não está no banco. */
    private final Set<Long> started = new HashSet<>();
    private final Context context;
    private final String table;

    /** @param table um nome fixo do código, porque entra direto no SQL */
    public Handover(Context context, String table) {
        this.context = context;
        this.table = table;
    }

    /** Ao ligar: o que ficou no meio de uma entrega passa para a administração. @return os donos, um para cada linha */
    public CompletableFuture<List<UUID>> recover() {
        return context.write(connection -> Sql.list(connection, "UPDATE " + table
                + " SET state = 'REVIEW' WHERE state = 'DELIVERING' RETURNING player_uuid", row -> UUID.fromString(row.getString(1))));
    }

    /**
     * Reserva o que espera entrega. O mesmo pedido feito de novo já não encontra estas linhas.
     *
     * @param player de quem, ou {@code null} para todos
     */
    public <T> CompletableFuture<List<T>> reserve(@Nullable UUID player, int limit, String columns, Sql.Row<T> row) {
        return context.write(connection -> Sql.list(connection, "UPDATE " + table + " SET state = 'DELIVERING' "
                + "WHERE id IN (SELECT id FROM " + table + " WHERE state = 'WAITING' AND (? IS NULL OR player_uuid = ?) "
                + "ORDER BY id LIMIT ?) RETURNING " + columns, row, player, player, limit));
    }

    /** Chamado logo antes de entregar. */
    public void start(long id) {
        started.add(id);
    }

    /** Grava o que aconteceu com o que foi reservado. Se a gravação falhar, as linhas ficam para a administração. */
    public CompletableFuture<Void> finish(Collection<Long> delivered, Collection<Long> notDelivered, Collection<Long> doubtful,
                                          Saving more) {
        return context.<Void>write(connection -> {
            for (long id : delivered) {
                Sql.update(connection, "DELETE FROM " + table + " WHERE id = ?", id);
            }
            setState(connection, table, notDelivered, "WAITING");
            setState(connection, table, doubtful, "REVIEW");
            more.save(connection);
            return null;
        }).thenRun(() -> {
            started.removeAll(delivered);
            started.removeAll(notDelivered);
            started.removeAll(doubtful);
        });
    }

    /** Algo gravado junto com o resultado da entrega. */
    @FunctionalInterface
    public interface Saving {

        Saving NOTHING = connection -> { };

        void save(Connection connection) throws SQLException;
    }

    private static void setState(Connection connection, String table, Collection<Long> ids, String state) throws SQLException {
        for (long id : ids) {
            Sql.update(connection, "UPDATE " + table + " SET state = ? WHERE id = ?", state, id);
        }
    }

    /** Ao desligar: o que foi reservado e nem começou a ser entregue volta a esperar. */
    public void stop() {
        Set<Long> doubtful = Set.copyOf(started);
        context.logFailure(context.database().transaction(connection -> {
            for (long id : Sql.list(connection, "SELECT id FROM " + table + " WHERE state = 'DELIVERING'", row -> row.getLong(1))) {
                if (!doubtful.contains(id)) {
                    setState(connection, table, List.of(id), "WAITING");
                }
            }
            return null;
        }), "Falha ao devolver entregas que não começaram à tabela " + table + ".");
    }

    // Conferência

    /** O que espera a administração para um jogador: as pilhas do guarda-volumes e os pagamentos, pelo id. */
    public record Review(Set<Long> items, Map<Long, Double> payments) {

        public double money() {
            return payments.values().stream().mapToDouble(Double::doubleValue).sum();
        }

        public boolean isEmpty() {
            return items.isEmpty() && payments.isEmpty();
        }

        public Review onlyItems() {
            return new Review(items, Map.of());
        }

        public Review onlyMoney() {
            return new Review(Set.of(), payments);
        }
    }

    public static Review inReview(Connection connection, UUID player) throws SQLException {
        Map<Long, Double> payments = new HashMap<>();
        Sql.list(connection, "SELECT id, amount FROM " + PAYOUTS + " WHERE state = 'REVIEW' AND player_uuid = ?",
                row -> payments.put(row.getLong(1), row.getDouble(2)), player);
        return new Review(new HashSet<>(Sql.list(connection, "SELECT id FROM " + ITEMS + " WHERE state = 'REVIEW' AND player_uuid = ?",
                row -> row.getLong(1), player)), payments);
    }

    /**
     * Alguém conferiu. O que não chegou volta a esperar entrega; o que chegou fica guardado como {@code CLOSED} e não
     * sai mais, para uma resposta errada ainda ter conserto.
     *
     * @param chosen o que a pessoa viu; o que entrou em conferência depois disso não muda
     * @return o que mudou, sem o que outra pessoa já tinha respondido
     */
    public static Review answer(Connection connection, UUID player, Review chosen, boolean arrived, UUID admin) throws SQLException {
        Review changed = inReview(connection, player);
        changed.items().retainAll(chosen.items());
        changed.payments().keySet().retainAll(chosen.payments().keySet());
        if (!changed.isEmpty()) {
            String state = arrived ? "CLOSED" : "WAITING";
            setState(connection, ITEMS, changed.items(), state);
            setState(connection, PAYOUTS, changed.payments().keySet(), state);
            AuditLog.insert(connection, new AuditLog.Entry(null, admin, arrived ? "DELIVERY_CLOSED" : "DELIVERY_RELEASED", null,
                    "jogador=" + player + "; pilhas=" + changed.items().size() + "; dinheiro=" + changed.money()));
        }
        return changed;
    }
}
