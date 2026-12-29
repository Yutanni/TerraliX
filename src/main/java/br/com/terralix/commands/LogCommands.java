package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.platform.Platform;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import java.util.Optional;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** {@code /terreno logs}: o que aconteceu no terreno. */
public final class LogCommands implements CommandGroup {

    private static final int PAGE_SIZE = 10;

    private final CommandSupport support;
    private final BlockLog log;
    private final LogQuery query;
    private final Server server;

    public LogCommands(CommandSupport support, BlockLog log, Server server) {
        this.support = support;
        this.log = log;
        this.query = new LogQuery(support);
        this.server = server;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSender>> claimNodes() {
        return List.of(action("logs", Permissions.CLAIM_LOGS, support.player(BlockLog.MODULE, p -> show(p, "")))
                .then(query.argument(server).executes(support.run(BlockLog.MODULE,
                        (p, c) -> show(p, getString(c, "filtros"))))));
    }

    private void show(Player player, String text) {
        Optional<Filters> filters = Filters.parse(text, LogQuery.KEYS);
        if (filters.isEmpty()) {
            support.sendUsage(player, "/terreno logs [jogador:nome] [acao:tipo] [tempo:2d] [raio:10]");
            return;
        }
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim ->
                query.filter(player, filters.get()).ifPresent(filter -> {
                    int page = filters.get().page();
                    // Um registro a mais só para saber se há outra página.
                    support.whenDone(player, log.search(filter.in(claim.id()), PAGE_SIZE + 1, (page - 1) * PAGE_SIZE), found -> {
                        support.send(player, found.isEmpty() ? "logs.vazio" : "logs.titulo", unparsed("terreno", claim.name()));
                        found.stream().limit(PAGE_SIZE).map(query::line).forEach(line -> Platform.current().send(player, line));
                        support.sendPages(player, page, found.size() > PAGE_SIZE ? page + 1 : page,
                                target -> "/terreno logs " + filters.get().atPage(target));
                    });
                }));
    }
}
