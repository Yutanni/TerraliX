package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.admin.log.LogFilter;
import br.com.terralix.admin.rollback.RollbackService;
import br.com.terralix.core.Context;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/** {@code /terreno admin rollback}. */
public final class RollbackCommands implements CommandGroup {

    private final CommandSupport support;
    private final Context context;
    private final BlockLog log;
    private final LogQuery query;
    private final RollbackService rollbacks;

    public RollbackCommands(CommandSupport support, Context context, BlockLog log, RollbackService rollbacks) {
        this.support = support;
        this.context = context;
        this.log = log;
        this.query = new LogQuery(support);
        this.rollbacks = rollbacks;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(node("rollback", player -> preview(player, ""))
                .then(node("confirmar", this::confirm))
                .then(node("cancelar", player -> support.send(player,
                        rollbacks.cancel(player.getUniqueId()) ? "rollback.cancelado" : "nada-a-confirmar")))
                .then(node("desfazer", this::undo))
                .then(query.argument(context.server()).executes(support.run(BlockLog.MODULE,
                        (p, c) -> preview(p, getString(c, "filtros"))))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> node(String name, Consumer<Player> handler) {
        return action(name, Permissions.ADMIN_ROLLBACK, support.player(BlockLog.MODULE, handler));
    }

    /** Sem raio vale para o terreno em que a pessoa está; com raio, para tudo em volta. */
    private void preview(Player player, String text) {
        Optional<Filters> filters = Filters.parse(text, LogQuery.KEYS);
        // Sem um prazo, um engano desfaria tudo o que já foi construído.
        if (filters.isEmpty() || filters.get().get("tempo").isEmpty()) {
            support.sendUsage(player, "/terreno admin rollback tempo:2h [jogador:nome] [acao:tipo] [raio:10]");
            return;
        }
        if (filters.get().get("raio").isPresent()) {
            query.filter(player, filters.get()).ifPresent(filter -> preview(player, filter));
        } else {
            support.claimHere(player).ifPresent(claim -> query.filter(player, filters.get())
                    .ifPresent(filter -> preview(player, filter.in(claim.id()))));
        }
    }

    private void preview(Player player, LogFilter filter) {
        int maximum = context.settings().get().logs().maxRollback();
        support.whenDone(player, log.changes(filter, maximum + 1), entries -> {
            if (entries.size() > maximum) {
                support.send(player, "rollback.demais", unparsed("maximo", String.valueOf(maximum)));
                return;
            }
            int blocks = rollbacks.preview(player, entries);
            support.send(player, blocks == 0 ? "rollback.vazio" : "rollback.previa",
                    unparsed("blocos", String.valueOf(blocks)), unparsed("registros", String.valueOf(entries.size())));
        });
    }

    private void confirm(Player player) {
        run(player, rollbacks::confirm, "nada-a-confirmar");
    }

    private void undo(Player player) {
        run(player, rollbacks::undo, "rollback.nada-a-refazer");
    }

    @FunctionalInterface
    private interface Work {

        boolean start(UUID admin, Consumer<RollbackService.Result> finished);
    }

    private void run(Player player, Work work, String nothing) {
        if (rollbacks.isRunning()) {
            support.send(player, "rollback.em-andamento");
        } else if (work.start(player.getUniqueId(), result -> support.send(player,
                result.undo() ? "rollback.refeito" : "rollback.feito",
                unparsed("blocos", String.valueOf(result.changed())),
                unparsed("pulados", String.valueOf(result.skipped()))))) {
            support.send(player, "rollback.comecou");
        } else {
            support.send(player, nothing);
        }
    }
}
