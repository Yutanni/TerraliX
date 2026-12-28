package br.com.terralix.economy;

import java.util.Optional;
import java.util.UUID;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Server;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Fala com o Vault. Esta classe só é carregada quando ele está instalado. */
final class VaultEconomy implements EconomyGateway {

    private final Server server;
    private final Economy economy;

    private VaultEconomy(Server server, Economy economy) {
        this.server = server;
        this.economy = economy;
    }

    static Optional<EconomyGateway> find(Server server) {
        RegisteredServiceProvider<Economy> provider = server.getServicesManager().getRegistration(Economy.class);
        return provider == null || !provider.getProvider().isEnabled()
                ? Optional.empty() : Optional.of(new VaultEconomy(server, provider.getProvider()));
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public boolean has(UUID player, double amount) {
        return economy.has(server.getOfflinePlayer(player), amount);
    }

    @Override
    public boolean withdraw(UUID player, double amount) {
        return has(player, amount) && economy.withdrawPlayer(server.getOfflinePlayer(player), amount).transactionSuccess();
    }

    @Override
    public boolean deposit(UUID player, double amount) {
        return economy.depositPlayer(server.getOfflinePlayer(player), amount).transactionSuccess();
    }

    @Override
    public double balance(UUID player) {
        return economy.getBalance(server.getOfflinePlayer(player));
    }

    @Override
    public String format(double amount) {
        return economy.format(amount);
    }
}
