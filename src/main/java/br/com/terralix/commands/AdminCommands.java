package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.ClaimAdministration;
import br.com.terralix.admin.log.BlockLog;
import br.com.terralix.admin.log.LogFilter;
import br.com.terralix.admin.log.LogKind;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimProblem;
import br.com.terralix.claims.ProblemText;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.Messages;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.social.visit.VisitTracker;
import br.com.terralix.social.visit.VisitTravel;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.stream.Collectors;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Os comandos da administração sobre os terrenos de qualquer pessoa. */
public final class AdminCommands implements CommandGroup {

    private static final int HISTORY_PAGE = 10;
    private static final int MAX_STEP = 1_000;
    private static final int MAX_POINTS = 1_000;

    private final Confirmations<Long> removals = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final Context context;
    private final ClaimAdministration administration;
    private final ProblemText problems;
    private final BlockLog log;
    private final LogQuery query;
    private final VisitTravel travel;
    private final VisitTracker tracker;
    private final ReputationService reputation;
    private final MailService mail;

    public AdminCommands(CommandSupport support, Context context, ClaimAdministration administration,
                         ProblemText problems, BlockLog log, VisitTravel travel, VisitTracker tracker,
                         ReputationService reputation, MailService mail) {
        this.support = support;
        this.context = context;
        this.administration = administration;
        this.problems = problems;
        this.log = log;
        this.query = new LogQuery(support);
        this.travel = travel;
        this.tracker = tracker;
        this.reputation = reputation;
        this.mail = mail;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(
                action("listar", Permissions.ADMIN_CLAIMS, support.player(p -> list(p, 1)))
                        .then(page(this::list)),
                action("visualizar", Permissions.ADMIN_CLAIMS, support.usage("/terreno admin visualizar <jogador>"))
                        .then(support.playerName().executes(support.run((p, c) -> view(p, getString(c, "jogador"), 1)))
                                .then(page((p, page, c) -> view(p, getString(c, "jogador"), page)))),
                claim("ir", Permissions.ADMIN_CLAIMS, "", this::go),
                action("permissoes", Permissions.ADMIN_CLAIMS, support.usage("/terreno admin permissoes <jogador>"))
                        .then(support.playerName().executes(support.run(
                                (p, c) -> inspect(p, getString(c, "jogador"))))),
                action("sobreposicoes", Permissions.ADMIN_CLAIMS, support.player(this::overlaps)),
                action("estatisticas", Permissions.ADMIN_CLAIMS, support.player(this::statistics)),
                action("historico", Permissions.ADMIN_CLAIMS, support.player(p -> history(p, 1)))
                        .then(page(this::history)),
                claim("deletar", Permissions.ADMIN_DELETE, "", this::askToRemove)
                        .then(action("confirmar", Permissions.ADMIN_DELETE, support.player(this::remove))),
                action("transferir", Permissions.ADMIN_EDIT, support.usage("/terreno admin transferir <id> <jogador>"))
                        .then(argument("id", longArg(1)).then(support.playerName().executes(support.run((p, c) ->
                                byId(p, getLong(c, "id")).ifPresent(claim -> transfer(p, claim, getString(c, "jogador"))))))),
                action("expandir", Permissions.ADMIN_EDIT, support.usage("/terreno admin expandir <id> <quantidade>"))
                        .then(argument("id", longArg(1)).then(argument("quantidade", integer(1, MAX_STEP))
                                .executes(support.run((p, c) -> byId(p, getLong(c, "id")).ifPresent(claim ->
                                        expand(p, claim, getInteger(c, "quantidade"))))))),
                action("forcarentrada", Permissions.ADMIN_EDIT,
                        support.usage("/terreno admin forcarentrada <jogador> <id>"))
                        .then(support.playerName().then(argument("id", longArg(1)).executes(support.run((p, c) ->
                                byId(p, getLong(c, "id")).ifPresent(claim -> forceEntry(p, getString(c, "jogador"), claim)))))),
                action("mundos", Permissions.ADMIN_EDIT, support.player(this::worlds))
                        .then(action("associar", Permissions.ADMIN_EDIT,
                                support.usage("/terreno admin mundos associar <identificador> <mundo>"))
                                .then(argument("identificador", word()).then(argument("mundo", greedyString())
                                        .executes(support.run((p, c) ->
                                                reassign(p, getString(c, "identificador"), getString(c, "mundo"))))))),
                action("reputacao", Permissions.ADMIN_REPUTATION,
                        support.usage("/terreno admin reputacao <jogador> <pontos> [motivo]"))
                        .then(support.playerName().then(argument("pontos", integer(-MAX_POINTS, MAX_POINTS))
                                .executes(reputation(c -> ""))
                                .then(argument("motivo", greedyString()).executes(reputation(c -> getString(c, "motivo")))))));
    }

    @FunctionalInterface
    private interface PageHandler {

        void show(Player player, int page, CommandContext<CommandSourceStack> context);
    }

    private RequiredArgumentBuilder<CommandSourceStack, Integer> page(PageHandler handler) {
        return argument("pagina", integer(1))
                .executes(support.run((p, c) -> handler.show(p, getInteger(c, "pagina"), c)));
    }

    private RequiredArgumentBuilder<CommandSourceStack, Integer> page(ObjIntConsumer<Player> handler) {
        return page((p, page, c) -> handler.accept(p, page));
    }

    /** Um comando sobre o terreno de um número. */
    private LiteralArgumentBuilder<CommandSourceStack> claim(String name, String permission, String more,
                                                             BiConsumer<Player, Claim> handler) {
        return action(name, permission, support.usage("/terreno admin " + name + " <id>" + more))
                .then(argument("id", longArg(1)).executes(support.run((p, c) ->
                        byId(p, getLong(c, "id")).ifPresent(claim -> handler.accept(p, claim)))));
    }

    private Optional<Claim> byId(Player player, long id) {
        Optional<Claim> claim = context.claims().byId(id);
        if (claim.isEmpty()) {
            support.send(player, "admin.terreno.inexistente", unparsed("id", String.valueOf(id)));
        }
        return claim;
    }

    // Consultas

    private void list(Player player, int page) {
        List<Claim> all = context.claims().all().stream().sorted(Comparator.comparingLong(Claim::id)).toList();
        support.sendList(player, all, page, "admin.terreno.todos", number -> "/terreno admin listar " + number,
                claim -> line(player, claim));
    }

    private void view(Player player, String name, int page) {
        support.target(player, name, List.of()).ifPresent(target -> {
            List<Claim> theirs = context.claims().all().stream()
                    .filter(claim -> claim.roleOf(target) != ClaimRole.VISITOR)
                    .sorted(Comparator.comparing((Claim claim) -> !claim.isOwnedBy(target)).thenComparingLong(Claim::id))
                    .toList();
            support.sendList(player, theirs, page, "admin.terreno.de-jogador",
                    number -> "/terreno admin visualizar " + name + " " + number, claim -> line(player, claim),
                    unparsed("jogador", support.name(target)));
        });
    }

    private void line(Player player, Claim claim) {
        support.send(player, "admin.terreno.linha", unparsed("id", String.valueOf(claim.id())),
                unparsed("terreno", claim.name()), unparsed("dono", support.name(claim.owner())),
                unparsed("onde", support.where(claim)), unparsed("blocos", String.valueOf(claim.area().blocks())),
                unparsed("nivel", context.settings().get().level(claim.level()).name()));
    }

    /** O que alguém pode fazer no ponto em que o administrador está, sem contar o bypass. */
    private void inspect(Player player, String name) {
        support.claimHere(player).ifPresent(claim ->
                support.target(player, name, claim.members().keySet()).ifPresent(target -> {
                    Location at = player.getLocation();
                    Subdivision subdivision = claim.subdivisionAt(at.getBlockX(), at.getBlockY(), at.getBlockZ());
                    support.send(player, "admin.terreno.permissoes", unparsed("jogador", support.name(target)),
                            unparsed("lugar", subdivision == null ? claim.name() : claim.name() + "/" + subdivision.name()),
                            component("cargo", support.roleName(claim.roleOf(target))),
                            component("permissoes", support.actions(action ->
                                    context.access().allows(claim, subdivision, target, action))));
                    if (claim.visiting().blocked().contains(target)) {
                        support.send(player, "admin.terreno.bloqueado");
                    }
                }));
    }

    private void overlaps(Player player) {
        List<Map.Entry<Claim, Claim>> found = administration.overlaps();
        support.send(player, found.isEmpty() ? "admin.terreno.sem-sobreposicoes" : "admin.terreno.sobreposicoes",
                unparsed("quantidade", String.valueOf(found.size())));
        found.stream().limit(CommandSupport.PAGE_SIZE).forEach(pair -> {
            line(player, pair.getKey());
            line(player, pair.getValue());
        });
    }

    private void statistics(Player player) {
        support.whenDone(player, administration.totals(), totals -> {
            String levels = totals.byLevel().entrySet().stream()
                    .map(entry -> context.settings().get().level(entry.getKey()).name() + ": " + entry.getValue())
                    .collect(Collectors.joining(", "));
            support.send(player, "admin.numeros.titulo");
            support.send(player, "admin.numeros.terrenos", unparsed("terrenos", String.valueOf(totals.claims())),
                    unparsed("donos", String.valueOf(totals.owners())), unparsed("blocos", String.valueOf(totals.blocks())),
                    unparsed("abandonados", String.valueOf(totals.abandoned())));
            support.send(player, "admin.numeros.niveis", unparsed("niveis", levels.isEmpty() ? "-" : levels));
            support.send(player, "admin.numeros.pessoas", unparsed("membros", String.valueOf(totals.members())),
                    unparsed("subterrenos", String.valueOf(totals.subdivisions())),
                    unparsed("alugados", String.valueOf(totals.rentals())));
            support.send(player, "admin.numeros.registros", unparsed("visitas", String.valueOf(totals.visits())),
                    unparsed("registros", String.valueOf(totals.logs())));
        });
    }

    private void history(Player player, int page) {
        support.whenDone(player, log.search(LogFilter.ALL.of(Set.of(LogKind.MANAGEMENT)), HISTORY_PAGE + 1,
                (page - 1) * HISTORY_PAGE), entries -> {
            support.send(player, entries.isEmpty() ? "admin.terreno.historico-vazio" : "admin.terreno.historico");
            entries.stream().limit(HISTORY_PAGE).forEach(entry -> support.messages().deliver(player, query.line(entry)));
            support.sendPages(player, page, entries.size() > HISTORY_PAGE ? page + 1 : page,
                    number -> "/terreno admin historico " + number);
        });
    }

    // Mudanças

    private void go(Player player, Claim claim) {
        travel.force(player, claim, () -> support.send(player, "visita.chegou", unparsed("terreno", claim.name())));
    }

    private void forceEntry(Player player, String name, Claim claim) {
        Player target = player.getServer().getPlayerExact(name);
        if (target == null) {
            support.send(player, "jogador-fora", unparsed("jogador", name));
            return;
        }
        tracker.letIn(target.getUniqueId(), claim);
        travel.force(target, claim, () -> {
            administration.record(claim, player.getUniqueId(), "ENTRY_FORCED", "jogador=" + target.getUniqueId());
            support.send(target, "admin.terreno.foi-levado", unparsed("terreno", claim.name()));
            support.send(player, "admin.terreno.levou", unparsed("jogador", target.getName()),
                    unparsed("terreno", claim.name()));
        });
    }

    private void askToRemove(Player player, Claim claim) {
        removals.ask(player.getUniqueId(), claim.id());
        support.ask(player, "admin.terreno.confirmar-remocao", unparsed("terreno", claim.name()),
                unparsed("dono", support.name(claim.owner())),
                unparsed("dias", String.valueOf(context.settings().get().claims().keepAbandoned().toDays())));
    }

    private void remove(Player player) {
        removals.take(player.getUniqueId()).flatMap(context.claims()::byId).ifPresentOrElse(claim ->
                support.whenDone(player, administration.remove(claim, player.getUniqueId(), "comando"), ignored -> {
                    support.send(player, "admin.terreno.removido", unparsed("terreno", claim.name()),
                            unparsed("id", String.valueOf(claim.id())));
                    mail.notify(claim.owner(), "admin.terreno.dono-removido", unparsed("terreno", claim.name()));
                }), () -> support.send(player, "nada-a-confirmar"));
    }

    private void transfer(Player player, Claim claim, String name) {
        support.target(player, name, claim.members().keySet()).ifPresent(target -> {
            if (claim.isOwnedBy(target)) {
                support.send(player, "terreno.transferir.ja-e-dono", unparsed("jogador", support.name(target)));
                return;
            }
            support.whenDone(player, administration.transfer(claim, target, player.getUniqueId()), ignored -> {
                support.send(player, "terreno.transferir.sucesso", unparsed("terreno", claim.name()),
                        unparsed("jogador", support.name(target)));
                mail.notify(claim.owner(), "admin.terreno.dono-removido", unparsed("terreno", claim.name()));
                // O nome muda se quem recebe já tinha um igual.
                mail.notify(target, "terreno.transferir.recebido", unparsed("terreno",
                        context.claims().byId(claim.id()).map(Claim::name).orElse(claim.name())));
            });
        });
    }

    /** Passa por cima do nível e do saldo do dono, mas não de outros terrenos. */
    private void expand(Player player, Claim claim, int blocks) {
        ClaimArea old = claim.area();
        ClaimArea area = new ClaimArea(old.world(), old.minX() - blocks, old.minZ() - blocks, old.maxX() + blocks,
                old.maxZ() + blocks);
        Optional<ClaimProblem> problem = context.claims().checkPlace(claim, area);
        if (problem.isPresent()) {
            support.send(player, "terreno.tamanho.recusado", component("motivo", problems.of(problem.get(), area,
                    claim.owner(), context.settings().get().limits(claim))));
            return;
        }
        support.whenDone(player, context.claims().resize(claim, area, player.getUniqueId()), ignored ->
                support.send(player, "terreno.tamanho.expandido", unparsed("terreno", claim.name()),
                        unparsed("blocos", String.valueOf(area.blocks())), unparsed("largura", String.valueOf(area.width())),
                        unparsed("comprimento", String.valueOf(area.length()))));
    }

    private Command<CommandSourceStack> reputation(Function<CommandContext<CommandSourceStack>, String> reason) {
        return support.run(ReputationService.MODULE, (player, c) ->
                support.target(player, getString(c, "jogador"), List.of()).ifPresent(target ->
                        support.whenDone(player, reputation.adjust(target, getInteger(c, "pontos"), player.getUniqueId(),
                                reason.apply(c).strip()), total -> support.send(player, "admin.reputacao",
                                unparsed("jogador", support.name(target)), unparsed("pontos", String.valueOf(total)),
                                component("titulo", reputation.title(total))))));
    }

    // Mundos

    private void worlds(Player player) {
        support.send(player, "admin.mundos.titulo");
        administration.worlds().forEach(world -> support.send(player,
                world.name() == null ? "admin.mundos.perdido" : "admin.mundos.linha",
                unparsed("mundo", world.name() == null ? "?" : world.name()),
                unparsed("identificador", world.id().toString()), unparsed("quantidade", String.valueOf(world.claims()))));
    }

    private void reassign(Player player, String id, String worldName) {
        World to = player.getServer().getWorld(worldName.strip());
        Optional<ClaimAdministration.ClaimWorld> from = administration.worlds().stream()
                .filter(world -> world.id().toString().equals(id)).findFirst();
        if (to == null || from.isEmpty()) {
            support.send(player, "admin.mundos.inexistente");
        } else if (from.get().name() != null) {
            // Um mundo que ainda existe continua com os terrenos dele.
            support.send(player, "admin.mundos.existe", unparsed("mundo", from.get().name()));
        } else if (!administration.fits(from.get().id(), to.getUID())) {
            support.send(player, "admin.mundos.ocupado", unparsed("mundo", to.getName()));
        } else {
            support.whenDone(player, administration.reassign(from.get().id(), to, player.getUniqueId()), ignored ->
                    support.send(player, "admin.mundos.associado", unparsed("mundo", to.getName()),
                            unparsed("quantidade", String.valueOf(from.get().claims()))));
        }
    }
}
