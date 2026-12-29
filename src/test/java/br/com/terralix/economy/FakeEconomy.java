package br.com.terralix.economy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dinheiro na memória, no lugar do Vault. */
public final class FakeEconomy implements EconomyGateway {

    private final Map<UUID, Double> balances = new HashMap<>();

    public boolean available = true;
    /** Se recusa todo depósito. */
    public boolean refusing;
    /** Se todo depósito acaba em erro, depois de o dinheiro ter entrado. */
    public boolean crashing;
    /** Se mostrar um valor acaba em erro. */
    public boolean speechless;

    public void set(UUID player, double amount) {
        balances.put(player, amount);
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    @Override
    public boolean has(UUID player, double amount) {
        return balance(player) >= amount;
    }

    @Override
    public boolean withdraw(UUID player, double amount) {
        boolean enough = has(player, amount);
        if (enough) {
            balances.merge(player, -amount, Double::sum);
        }
        return enough;
    }

    @Override
    public boolean deposit(UUID player, double amount) {
        if (!refusing) {
            balances.merge(player, amount, Double::sum);
        }
        if (crashing) {
            throw new IllegalStateException("economia quebrada");
        }
        return !refusing;
    }

    @Override
    public double balance(UUID player) {
        return balances.getOrDefault(player, 0.0);
    }

    @Override
    public String format(double amount) {
        if (speechless) {
            throw new IllegalStateException("economia quebrada");
        }
        return "$" + (long) amount;
    }
}
