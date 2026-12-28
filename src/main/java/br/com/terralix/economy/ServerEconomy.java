package br.com.terralix.economy;

import br.com.terralix.config.Language;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Server;

/**
 * O dinheiro pelo Vault, que serve para quase todo plugin de economia. A busca acontece a cada
 * uso, porque a economia pode ligar depois do TerraliX.
 */
public final class ServerEconomy implements EconomyGateway {

    private final Server server;

    public ServerEconomy(Server server) {
        this.server = server;
    }

    /** As classes do Vault só podem ser tocadas depois de saber que ele existe. */
    private Optional<EconomyGateway> find() {
        return server.getPluginManager().isPluginEnabled("Vault") ? VaultEconomy.find(server) : Optional.empty();
    }

    @Override
    public boolean isAvailable() {
        return find().isPresent();
    }

    @Override
    public boolean has(UUID player, double amount) {
        return find().map(economy -> economy.has(player, amount)).orElse(false);
    }

    @Override
    public boolean withdraw(UUID player, double amount) {
        return find().map(economy -> economy.withdraw(player, amount)).orElse(false);
    }

    @Override
    public boolean deposit(UUID player, double amount) {
        return find().map(economy -> economy.deposit(player, amount)).orElse(false);
    }

    @Override
    public double balance(UUID player) {
        return find().map(economy -> economy.balance(player)).orElse(0.0);
    }

    @Override
    public String format(double amount) {
        return find().map(economy -> economy.format(amount))
                .orElseGet(() -> Language.current().money(amount));
    }
}
