package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.inactivity.Inactivity;
import br.com.terralix.admin.inactivity.InactivityService;
import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import org.bukkit.entity.Player;

/** {@code /terreno admin inativos} e {@code inativo}: a decisão sobre terrenos parados. */
public final class InactivityCommands implements CommandGroup {

    private final Confirmations<Long> releases = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final Context context;
    private final InactivityService inactivity;

    public InactivityCommands(CommandSupport support, Context context, InactivityService inactivity) {
        this.support = support;
        this.context = context;
        this.inactivity = inactivity;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(
                action("inativos", Permissions.ADMIN_INACTIVE, support.player(InactivityService.MODULE, p -> list(p, 1)))
                        .then(argument("pagina", integer(1)).executes(support.run(InactivityService.MODULE,
                                (p, c) -> list(p, getInteger(c, "pagina"))))),
                action("inativo", Permissions.ADMIN_INACTIVE, support.usage("/terreno admin inativo <liberar|manter> <id>"))
                        .then(decision("liberar", this::askToRelease)
                                .then(action("confirmar", Permissions.ADMIN_INACTIVE,
                                        support.player(InactivityService.MODULE, this::release))))
                        .then(decision("manter", this::keep)));
    }

    private LiteralArgumentBuilder<CommandSourceStack> decision(String name, BiConsumer<Player, Inactivity> handler) {
        return action(name, Permissions.ADMIN_INACTIVE, support.usage("/terreno admin inativo " + name + " <id>"))
                .then(argument("id", longArg(1)).executes(support.run(InactivityService.MODULE, (p, c) -> {
                    long id = getLong(c, "id");
                    support.whenDone(p, inactivity.list(), all -> all.stream().filter(idle -> idle.claim().id() == id)
                            .findFirst().ifPresentOrElse(idle -> handler.accept(p, idle),
                                    () -> support.send(p, "inatividade.nao-parado", unparsed("id", String.valueOf(id)))));
                })));
    }

    private void list(Player player, int page) {
        support.whenDone(player, inactivity.list(), all -> support.sendList(player, all, page,
                all.isEmpty() ? "inatividade.vazio" : "inatividade.titulo", number -> "/terreno admin inativos " + number,
                idle -> support.send(player, idle.stage() == Inactivity.Stage.REVIEW ? "inatividade.linha-revisao"
                                : "inatividade.linha", unparsed("id", String.valueOf(idle.claim().id())),
                        unparsed("terreno", idle.claim().name()), unparsed("dono", support.name(idle.claim().owner())),
                        unparsed("dias", String.valueOf(Duration.between(idle.lastActivity(), Instant.now()).toDays())),
                        component("situacao", support.text("inatividade.situacao." + idle.stage().id())))));
    }

    private void askToRelease(Player player, Inactivity idle) {
        if (idle.stage() != Inactivity.Stage.REVIEW) {
            support.send(player, "inatividade.cedo", unparsed("terreno", idle.claim().name()));
            return;
        }
        releases.ask(player.getUniqueId(), idle.claim().id());
        support.send(player, "inatividade.confirmar", unparsed("terreno", idle.claim().name()),
                unparsed("dono", support.name(idle.claim().owner())),
                unparsed("dias", String.valueOf(context.settings().get().claims().keepAbandoned().toDays())));
    }

    /** O dono pode ter voltado entre o pedido e a confirmação. */
    private void release(Player player) {
        Optional<Claim> claim = releases.take(player.getUniqueId()).flatMap(context.claims()::byId);
        if (claim.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        support.whenDone(player, inactivity.of(claim.get()), idle -> {
            if (idle.isEmpty() || idle.get().stage() != Inactivity.Stage.REVIEW) {
                support.send(player, "inatividade.nao-parado", unparsed("id", String.valueOf(claim.get().id())));
                return;
            }
            support.whenDone(player, inactivity.release(claim.get(), player.getUniqueId()), ignored ->
                    support.send(player, "inatividade.liberado", unparsed("terreno", claim.get().name())));
        });
    }

    private void keep(Player player, Inactivity idle) {
        support.whenDone(player, inactivity.keep(idle.claim(), player.getUniqueId()), ignored ->
                support.send(player, "inatividade.mantido", unparsed("terreno", idle.claim().name())));
    }
}
