package br.com.terralix.economy;

import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Entrega o dinheiro que sai do aluguel e da imobiliária. Cada valor é gravado junto com o que o causou e só some do
 * banco depois de entregue, então uma economia fora do ar atrasa o pagamento, mas não o perde.
 */
public final class Payouts {

    private record Payout(long id, UUID player, double amount, String reason) {
    }

    /** O que já foi entregue e espera sair do banco. */
    private final Set<Long> delivered = new HashSet<>();
    /** O que a economia recusou, para o console receber um aviso só. */
    private final Set<Long> refused = new HashSet<>();
    private final Context context;

    public Payouts(Context context) {
        this.context = context;
    }

    /** Usado dentro da transação que gera o pagamento. */
    public static void add(Connection connection, UUID player, double amount, String reason) throws SQLException {
        if (amount > 0) {
            Sql.update(connection, "INSERT INTO pending_payouts (player_uuid, amount, reason, created_at) VALUES (?, ?, ?, ?)",
                    player, amount, reason, System.currentTimeMillis());
        }
    }

    public void deliver() {
        if (!context.economy().isAvailable()) {
            return;
        }
        context.logFailure(context.read(connection -> Sql.list(connection,
                "SELECT id, player_uuid, amount, reason FROM pending_payouts ORDER BY id", row -> new Payout(row.getLong(1),
                        UUID.fromString(row.getString(2)), row.getDouble(3), row.getString(4))))
                .thenAccept(waiting -> waiting.forEach(this::deliver)), "Falha ao ler os pagamentos que esperam entrega.");
    }

    private void deliver(Payout payout) {
        if (delivered.contains(payout.id())) {
            return;
        }
        if (!context.economy().deposit(payout.player(), payout.amount())) {
            if (refused.add(payout.id())) {
                context.logger().severe("A economia recusou " + payout.amount() + " para " + payout.player() + " ("
                        + payout.reason() + "). O plugin vai continuar tentando.");
            }
            return;
        }
        delivered.add(payout.id());
        context.logFailure(context.write(connection ->
                        Sql.update(connection, "DELETE FROM pending_payouts WHERE id = ?", payout.id()))
                .thenRun(() -> delivered.remove(payout.id())), "O pagamento " + payout.id()
                + " foi entregue, mas continua na tabela pending_payouts.");
    }
}
