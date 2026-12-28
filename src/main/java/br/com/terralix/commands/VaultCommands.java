package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.vault.VaultEntry;
import br.com.terralix.economy.vault.VaultService;
import br.com.terralix.permissions.ClaimRole;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** {@code /terreno cofre}: o dinheiro que os membros juntam para o terreno. */
public final class VaultCommands implements CommandGroup {

    private static final int ENTRIES = 5;

    private final CommandSupport support;
    private final Context context;
    private final VaultService vaults;
    private final Payments payments;

    public VaultCommands(CommandSupport support, Context context, VaultService vaults, Payments payments) {
        this.support = support;
        this.context = context;
        this.vaults = vaults;
        this.payments = payments;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(action("cofre", Permissions.VAULT, support.player(VaultService.MODULE, this::show))
                .then(action("depositar", Permissions.VAULT, support.usage("/terreno cofre depositar <valor>"))
                        .then(EstateDesk.amount("valor").executes(support.run(VaultService.MODULE,
                                (p, c) -> deposit(p, EstateDesk.amount(c, "valor"))))))
                .then(action("retirar", Permissions.VAULT, support.usage("/terreno cofre retirar <valor>"))
                        .then(EstateDesk.amount("valor").executes(support.run(VaultService.MODULE,
                                (p, c) -> withdraw(p, EstateDesk.amount(c, "valor")))))));
    }

    private ClaimRole withdrawalRole() {
        return context.settings().get().economy().vaultRole();
    }

    private void show(Player player) {
        support.claimHere(player, ClaimRole.MEMBER).ifPresent(claim ->
                support.whenDone(player, vaults.statement(claim, ENTRIES), statement -> {
                    support.send(player, "cofre.titulo", unparsed("terreno", claim.name()),
                            unparsed("valor", payments.format(statement.balance())));
                    for (VaultEntry entry : statement.entries()) {
                        support.send(player, entry.amount() >= 0 ? "cofre.entrou" : "cofre.saiu",
                                unparsed("valor", payments.format(Math.abs(entry.amount()))),
                                unparsed("jogador", support.name(entry.player())),
                                unparsed("data", CommandSupport.date(entry.when())));
                    }
                    if (statement.entries().isEmpty()) {
                        support.send(player, "cofre.vazio");
                    }
                    Component withdrawal = support.isAtLeast(player, claim, withdrawalRole())
                            ? support.text("cofre.botao-retirar") : Component.empty();
                    support.send(player, "cofre.botoes", component("retirar", withdrawal));
                }));
    }

    private void deposit(Player player, double amount) {
        support.claimHere(player, ClaimRole.MEMBER).filter(claim -> isPositive(player, amount) && payments.canPay(player, amount))
                .ifPresent(claim -> support.whenDone(player, vaults.deposit(claim, player.getUniqueId(), amount), ignored ->
                        tell(player, claim, "cofre.depositou", "cofre.alguem-depositou", amount)));
    }

    private void withdraw(Player player, double amount) {
        support.claimHere(player, ClaimRole.MEMBER).filter(claim -> isPositive(player, amount)).ifPresent(claim -> {
            if (!support.isAtLeast(player, claim, withdrawalRole())) {
                support.send(player, "cofre.cargo", component("cargo", support.roleName(withdrawalRole())));
            } else if (!context.economy().isAvailable()) {
                support.send(player, "dinheiro.sem-economia");
            } else {
                support.whenDone(player, vaults.withdraw(claim, player.getUniqueId(), amount), taken -> {
                    if (taken) {
                        tell(player, claim, "cofre.retirou", "cofre.alguem-retirou", amount);
                    } else {
                        support.send(player, "cofre.falta", unparsed("valor", payments.format(amount)));
                    }
                });
            }
        });
    }

    private boolean isPositive(Player player, double amount) {
        if (amount <= 0) {
            support.send(player, "cofre.valor-invalido");
        }
        return amount > 0;
    }

    /** Quem divide o cofre fica sabendo na hora. */
    private void tell(Player player, Claim claim, String own, String others, double amount) {
        support.send(player, own, unparsed("valor", payments.format(amount)), unparsed("terreno", claim.name()));
        for (Player other : context.server().getOnlinePlayers()) {
            if (!other.equals(player) && claim.roleOf(other.getUniqueId()).isAtLeast(ClaimRole.MEMBER)) {
                support.send(other, others, unparsed("valor", payments.format(amount)), unparsed("terreno", claim.name()),
                        unparsed("jogador", player.getName()));
            }
        }
    }
}
