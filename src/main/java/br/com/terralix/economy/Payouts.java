package br.com.terralix.economy;

import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Entrega o dinheiro que sai do aluguel e da imobiliária. Cada valor é gravado junto com o que o causou e só some do
 * banco depois de entregue, então uma economia fora do ar atrasa o pagamento, mas não o perde. {@link Handover}
 * cuida para que nenhum seja pago duas vezes.
 */
public final class Payouts {

    private static final int BATCH = 200;

    private record Payout(long id, UUID player, double amount, String reason) {
    }

    /** O que a economia recusou, para o console receber um aviso só. */
    private final Set<Long> refused = new HashSet<>();
    private final Context context;
    private final Handover handover;

    public Payouts(Context context) {
        this.context = context;
        this.handover = new Handover(context, Handover.PAYOUTS);
    }

    /** Antes da primeira entrega, quando o servidor liga. */
    public void recover() {
        context.logFailure(handover.recover().thenAccept(players -> players.stream().distinct().forEach(player ->
                context.logger().severe("O servidor parou no meio de um pagamento para " + context.names().of(player)
                        + ". Confira o saldo e, se o dinheiro não chegou, use /terreno admin entregas "
                        + context.names().of(player) + "."))), "Falha ao conferir os pagamentos interrompidos.");
    }

    public void stop() {
        handover.stop();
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
        context.logFailure(handover.reserve(null, BATCH, "id, player_uuid, amount, reason", row -> new Payout(row.getLong(1),
                UUID.fromString(row.getString(2)), row.getDouble(3), row.getString(4))).thenCompose(this::deliver),
                "Falha ao entregar os pagamentos que esperam.");
    }

    private CompletableFuture<Void> deliver(List<Payout> reserved) {
        if (reserved.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        Set<Long> delivered = new HashSet<>();
        Set<Long> waiting = new HashSet<>();
        Set<Long> doubtful = new HashSet<>();
        for (Payout payout : reserved.stream().sorted(Comparator.comparingLong(Payout::id)).toList()) {
            handover.start(payout.id());
            try {
                (context.economy().deposit(payout.player(), payout.amount()) ? delivered : waiting).add(payout.id());
            } catch (RuntimeException e) {
                // O dinheiro pode ter entrado antes do erro: pagar de novo poderia pagar em dobro.
                doubtful.add(payout.id());
                context.logger().log(Level.SEVERE, "A economia falhou ao entregar " + payout.amount() + " para "
                        + context.names().of(payout.player()) + " (" + payout.reason() + "). Confira o saldo e, se o dinheiro "
                        + "não chegou, use /terreno admin entregas " + context.names().of(payout.player()) + ".", e);
            }
            if (waiting.contains(payout.id()) && refused.add(payout.id())) {
                context.logger().severe("A economia recusou " + payout.amount() + " para " + payout.player() + " ("
                        + payout.reason() + "). O plugin vai continuar tentando.");
            }
        }
        refused.removeAll(delivered);
        return handover.finish(delivered, waiting, doubtful, Handover.Saving.NOTHING);
    }
}
