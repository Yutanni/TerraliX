package br.com.terralix.economy.vault;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * O cofre de cada terreno. O saldo fica só no banco, onde uma retirada confere e desconta de uma vez, então duas
 * pessoas não tiram o mesmo dinheiro. Quando o terreno muda de dono ou acaba, o {@code ClaimRepository} devolve o
 * que há no cofre ao dono que sai.
 */
public final class VaultService implements Module {

    public static final String MODULE = "cofre";

    /** O que há no cofre e os últimos movimentos, dos mais novos para os mais antigos. */
    public record Statement(double balance, List<VaultEntry> entries) {
    }

    private static final Duration DELIVERY = Duration.ofMinutes(1);

    private final Context context;
    private final Payments payments;
    private final Payouts payouts;

    private @Nullable BukkitTask clock;

    public VaultService(Context context, Payments payments, Payouts payouts) {
        this.context = context;
        this.payments = payments;
        this.payouts = payouts;
    }

    @Override
    public String id() {
        return MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    /** Entrega também o que sobrou no cofre de um terreno que acabou. */
    @Override
    public void enable() {
        clock = context.tasks().repeat(DELIVERY, payouts::deliver);
    }

    @Override
    public void disable() {
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
    }

    /** Tira do jogador e põe no cofre. Se o terreno acabou nesse meio tempo, o dinheiro volta. */
    public CompletableFuture<Void> deposit(Claim claim, UUID player, double amount) {
        return payments.pay(player, amount, () -> context.write(connection -> {
            Sql.update(connection, "INSERT INTO claim_vaults (claim_id, balance) "
                    + "SELECT id, ? FROM claims WHERE id = ? AND abandoned_at IS NULL AND owner_uuid = ? "
                    + "ON CONFLICT (claim_id) DO UPDATE SET balance = balance + excluded.balance", amount, claim.id(), claim.owner());
            // Sem cofre, a chave estrangeira recusa o movimento e desfaz a transação inteira.
            record(connection, claim, player, amount);
            return null;
        }));
    }

    /** @return falso se o cofre não tem tudo isso */
    public CompletableFuture<Boolean> withdraw(Claim claim, UUID player, double amount) {
        return context.write(connection -> {
            // Meio centavo de folga cobre o arredondamento de muitas somas.
            int changed = Sql.update(connection, "UPDATE claim_vaults SET balance = MAX(0, balance - ?) "
                    + "WHERE claim_id = ? AND balance >= ? - 0.005", amount, claim.id(), amount);
            if (changed == 0) {
                return false;
            }
            record(connection, claim, player, -amount);
            Payouts.add(connection, player, amount, "retirada do cofre de " + claim.name());
            return true;
        }).thenApply(taken -> {
            if (taken) {
                payouts.deliver();
            }
            return taken;
        });
    }

    private static void record(Connection connection, Claim claim, UUID player, double amount)
            throws SQLException {
        Sql.update(connection, "INSERT INTO claim_vault_entries (claim_id, player_uuid, amount, created_at) VALUES (?, ?, ?, ?)",
                claim.id(), player, amount, System.currentTimeMillis());
    }

    public CompletableFuture<Statement> statement(Claim claim, int entries) {
        return context.read(connection -> new Statement(
                Sql.list(connection, "SELECT balance FROM claim_vaults WHERE claim_id = ?",
                        row -> row.getDouble(1), claim.id()).stream().findFirst().orElse(0.0),
                Sql.list(connection, "SELECT player_uuid, amount, created_at FROM claim_vault_entries WHERE claim_id = ? "
                        + "ORDER BY id DESC LIMIT ?", row -> new VaultEntry(UUID.fromString(row.getString(1)),
                                row.getDouble(2), Instant.ofEpochMilli(row.getLong(3))), claim.id(), entries)));
    }
}
