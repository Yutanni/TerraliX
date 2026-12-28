package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;

import br.com.terralix.claims.BlockBalance;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.BalanceSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** O extrato do saldo de blocos: de onde vieram, quanto está em uso e quanto sobra. */
public final class BalanceCommands implements CommandGroup {

    private static final int BAR = 24;
    private static final int MAX_GRANT = 100_000_000;

    private final CommandSupport support;
    private final Context context;
    private final BlockBalance balances;

    public BalanceCommands(CommandSupport support, Context context, BlockBalance balances) {
        this.support = support;
        this.context = context;
        this.balances = balances;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(action("saldo", Permissions.CLAIM_LIST,
                support.player(BlockBalance.MODULE, p -> statement(p, p.getUniqueId()))));
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(action("saldo", Permissions.ADMIN_EDIT, support.usage("/terreno admin saldo <jogador> [blocos]"))
                .then(support.playerName()
                        .executes(support.run(BlockBalance.MODULE, (p, c) ->
                                support.target(p, getString(c, "jogador"), List.of()).ifPresent(t -> statement(p, t))))
                        .then(argument("blocos", integer(-MAX_GRANT, MAX_GRANT)).executes(support.run(BlockBalance.MODULE,
                                (p, c) -> grant(p, getString(c, "jogador"), getInteger(c, "blocos")))))));
    }

    private void statement(Player viewer, UUID owner) {
        ClaimService claims = context.claims();
        BlockBalance.Account account = balances.of(owner);
        BalanceSettings rules = context.settings().get().balance();
        long total = claims.balance(owner);
        long spent = claims.spentBlocks(owner);
        long free = Math.max(0, total - spent);
        long forClaims = claims.boughtForClaims(owner);
        boolean own = viewer.getUniqueId().equals(owner);
        List<Claim> all = claims.ownedBy(owner);
        long unlimited = all.stream().filter(claim -> !claims.usesBalance(claim)).count();

        support.send(viewer, "saldo.titulo", Placeholder.unparsed("jogador", support.name(owner)));
        int filled = total == 0 ? BAR : (int) Math.min(BAR, Math.ceilDiv(spent * BAR, total));
        support.send(viewer, "saldo.barra", component("barra", support.text(spent > total ? "saldo.barra-passou" : "saldo.barra-cor",
                        Placeholder.unparsed("cheia", "|".repeat(filled)), Placeholder.unparsed("vazia", "|".repeat(BAR - filled)))),
                number("usados", spent), number("total", total),
                number("terrenos", all.size() - unlimited));
        support.send(viewer, "saldo.inicial", number("blocos", rules.initial()));
        if (account.earned() > 0 || rules.perHour() > 0) {
            boolean full = account.earned() >= rules.maximumPlayed();
            support.send(viewer, full ? "saldo.tempo-completo" : "saldo.tempo", number("blocos", account.earned()),
                    number("por-hora", rules.perHour()), number("maximo", rules.maximumPlayed()));
        }
        if (account.bought() + forClaims > 0) {
            support.send(viewer, "saldo.comprados", number("blocos", account.bought() + forClaims));
        }
        if (account.granted() != 0) {
            support.send(viewer, account.granted() > 0 ? "saldo.recebidos" : "saldo.retirados",
                    number("blocos", Math.abs(account.granted())));
        }
        long side = (long) Math.sqrt(free);
        support.send(viewer, spent > total ? "saldo.passou" : side < context.settings().get().claims().minSide()
                ? "saldo.livres-poucos" : "saldo.livres", number("blocos", spent > total ? spent - total : free), number("lado", side));
        if (unlimited > 0) {
            support.send(viewer, "saldo.sem-limite", number("quantidade", unlimited));
        }
        if (own) {
            boolean shop = context.isActive(Payments.MODULE) && viewer.hasPermission(Permissions.SHOP);
            support.send(viewer, shop ? "saldo.botoes-loja" : "saldo.botoes");
        }
    }

    private static TagResolver number(String key, long value) {
        return Placeholder.unparsed(key, CommandSupport.number(value));
    }

    private void grant(Player admin, String name, int blocks) {
        support.target(admin, name, List.of()).ifPresent(target -> support.whenDone(admin,
                balances.grant(target, blocks, admin.getUniqueId()), ignored -> {
                    support.send(admin, blocks >= 0 ? "saldo.admin-deu" : "saldo.admin-tirou",
                            Placeholder.unparsed("jogador", support.name(target)), number("blocos", Math.abs((long) blocks)),
                            number("total", context.claims().balance(target)));
                    Player online = admin.getServer().getPlayer(target);
                    if (online != null && blocks > 0) {
                        support.send(online, "saldo.voce-recebeu", number("blocos", blocks));
                    }
                }));
    }
}
