package br.com.terralix.claims;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.config.BalanceSettings;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Quantos blocos cada jogador pode somar nos terrenos dele e de onde eles vieram. Fica todo na
 * memória, porque o dono de um terreno pode não estar no servidor. Tudo roda na thread principal.
 */
public final class BlockBalance {

    public static final String MODULE = "saldo";

    /**
     * @param played  ganhos por tempo de jogo; guarda a fração de um bloco
     * @param bought  comprados na loja para o jogador
     * @param granted dados pela administração, ou tirados, se for negativo
     */
    public record Account(double played, long bought, long granted) {

        static final Account EMPTY = new Account(0, 0, 0);

        public long earned() {
            return (long) played;
        }
    }

    private final Map<UUID, Account> accounts = new HashMap<>();
    /** Contas com tempo de jogo que o banco ainda não tem. */
    private final Set<UUID> unsaved = new HashSet<>();
    private final Database database;
    private final Supplier<BalanceSettings> settings;
    private final Executor mainThread;

    private boolean active;

    public BlockBalance(Database database, Supplier<BalanceSettings> settings, Executor mainThread) {
        this.database = database;
        this.settings = settings;
        this.mainThread = mainThread;
    }

    /** Espera a leitura terminar: sem o saldo, o plugin recusaria terrenos que cabem nele. */
    void start() {
        accounts.clear();
        database.query(connection -> Sql.list(connection, "SELECT player_uuid, played, bought, granted FROM block_balances",
                row -> Map.entry(UUID.fromString(row.getString(1)),
                        new Account(row.getDouble(2), row.getLong(3), row.getLong(4))))).join()
                .forEach(entry -> accounts.put(entry.getKey(), entry.getValue()));
        active = true;
    }

    void stop() {
        active = false;
    }

    /** Se a soma dos terrenos tem limite. Sem ele, cada terreno só obedece à área do próprio nível. */
    public boolean isActive() {
        return active;
    }

    public Account of(UUID player) {
        return accounts.getOrDefault(player, Account.EMPTY);
    }

    /** O que o jogador tem fora o que foi comprado para um terreno. Nunca é negativo. */
    long total(UUID player) {
        Account account = of(player);
        return Math.max(0, settings.get().initial() + account.earned() + account.bought() + account.granted());
    }

    /** Soma uma parte de hora jogada, até o máximo que se ganha assim. */
    void addPlayed(UUID player, double hours) {
        BalanceSettings rules = settings.get();
        Account old = of(player);
        double played = Math.min(old.played() + hours * rules.perHour(), rules.maximumPlayed());
        // Um máximo que a administração diminuiu não tira o que já foi ganho.
        if (played > old.played()) {
            accounts.put(player, new Account(played, old.bought(), old.granted()));
            unsaved.add(player);
        }
    }

    /** Grava o tempo de jogo de todos de uma vez. */
    CompletableFuture<Void> save() {
        List<Map.Entry<UUID, Double>> changed = unsaved.stream().map(id -> Map.entry(id, of(id).played())).toList();
        unsaved.clear();
        if (changed.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return database.<Void>transaction(connection -> {
            for (Map.Entry<UUID, Double> entry : changed) {
                Sql.update(connection, "INSERT INTO block_balances (player_uuid, played) VALUES (?, ?) "
                        + "ON CONFLICT (player_uuid) DO UPDATE SET played = excluded.played", entry.getKey(), entry.getValue());
            }
            return null;
        }).whenCompleteAsync((ignored, error) -> {
            if (error != null) {
                changed.forEach(entry -> unsaved.add(entry.getKey()));
            }
        }, mainThread);
    }

    public CompletableFuture<Void> buy(UUID player, int blocks) {
        return add(player, blocks, 0, player, "BLOCKS_BOUGHT");
    }

    /** @param blocks negativo tira */
    public CompletableFuture<Void> grant(UUID player, long blocks, UUID admin) {
        return add(player, 0, blocks, admin, "BLOCKS_GRANTED");
    }

    private CompletableFuture<Void> add(UUID player, long bought, long granted, UUID actor, String action) {
        return database.transaction(connection -> {
            Sql.update(connection, "INSERT INTO block_balances (player_uuid, bought, granted) VALUES (?, ?, ?) "
                    + "ON CONFLICT (player_uuid) DO UPDATE SET bought = bought + excluded.bought, "
                    + "granted = granted + excluded.granted", player, bought, granted);
            AuditLog.insert(connection, new AuditLog.Entry(null, actor, action, null,
                    "jogador=" + player + "; blocos=" + (bought + granted)));
            return (Void) null;
        }).thenRunAsync(() -> {
            Account old = of(player);
            accounts.put(player, new Account(old.played(), old.bought() + bought, old.granted() + granted));
        }, mainThread);
    }
}
