package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.selection.SelectionService;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.claims.subdivision.Subdivision.Box;
import br.com.terralix.claims.subdivision.SubdivisionService;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.bukkit.entity.Player;

/** {@code /terreno sub}: os subterrenos. Quase tudo vale para o subterreno em que o jogador está. */
public final class SubdivisionCommands implements CommandGroup {

    private record Deletion(long claim, long subdivision) {
    }

    private static final String BOTTOM = "base";
    private static final String TOP = "topo";

    private final Confirmations<Deletion> deletions = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final ClaimService claims;
    private final SubdivisionService subdivisions;
    private final SelectionService selections;
    private final PermissionCommands permissions;
    private final PlayerNames names;
    private final Supplier<Settings> settings;

    public SubdivisionCommands(CommandSupport support, ClaimService claims, SubdivisionService subdivisions,
                               SelectionService selections, PermissionCommands permissions, PlayerNames names,
                               Supplier<Settings> settings) {
        this.support = support;
        this.claims = claims;
        this.subdivisions = subdivisions;
        this.selections = selections;
        this.permissions = permissions;
        this.names = names;
        this.settings = settings;
    }

    /** {@code sub} e {@code subterreno} fazem o mesmo. */
    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(node("sub"), node("subterreno"));
    }

    private LiteralArgumentBuilder<CommandSourceStack> node(String name) {
        String permission = Permissions.CLAIM_SUBDIVISION;
        LiteralArgumentBuilder<CommandSourceStack> node = action(name, permission, support.player(this::list))
                .then(action("listar", permission, support.player(this::list)))
                .then(action("info", permission, support.player(this::info)))
                .then(action("criar", permission, support.usage("/terreno sub criar <nome>"))
                        .then(support.freeText("nome", this::startCreating)))
                .then(action("nome", permission, support.usage("/terreno sub nome <nome>"))
                        .then(support.freeText("nome", this::rename)))
                .then(action("altura", permission, support.usage("/terreno sub altura <de> <até>"))
                        .then(choice("de", List.of(BOTTOM)).then(choice("ate", List.of(TOP)).executes(support.run(
                                (p, c) -> setHeight(p, getString(c, "de"), getString(c, "ate")))))))
                .then(action("restrito", permission, support.usage("/terreno sub restrito <sim|nao>"))
                        .then(choice("valor", List.of(CommandSupport.YES, CommandSupport.NO)).executes(support.run(
                                (p, c) -> restrict(p, getString(c, "valor"))))))
                .then(action("deletar", permission, support.player(this::askToDelete))
                        .then(action("confirmar", permission, support.player(this::delete))))
                .then(permissions.node(true));
        permissions.authorizationNodes().forEach(node::then);
        return node;
    }

    private void list(Player player) {
        support.claimHere(player).ifPresent(claim -> {
            if (claim.subdivisions().isEmpty()) {
                support.send(player, "sub.listar.vazio");
                return;
            }
            support.send(player, "sub.listar.titulo", unparsed("terreno", claim.name()),
                    unparsed("quantidade", String.valueOf(claim.subdivisions().size())),
                    unparsed("maximo", Settings.Level.text(settings.get().limits(claim).maxSubdivisions())));
            claim.subdivisions().forEach(s -> support.send(player, "sub.listar.linha", unparsed("subterreno", s.name()),
                    unparsed("x", String.valueOf(((long) s.box().minX() + s.box().maxX()) / 2)),
                    unparsed("z", String.valueOf(((long) s.box().minZ() + s.box().maxZ()) / 2)),
                    unparsed("blocos", String.valueOf(s.box().area(claim.area().world()).blocks()))));
        });
    }

    private void info(Player player) {
        support.claimHere(player).ifPresent(claim -> support.subdivisionHere(player, claim).ifPresent(subdivision -> {
            Box box = subdivision.box();
            support.send(player, "sub.info.titulo", unparsed("subterreno", subdivision.name()),
                    unparsed("terreno", claim.name()));
            support.send(player, "sub.info.area", unparsed("x1", String.valueOf(box.minX())),
                    unparsed("z1", String.valueOf(box.minZ())), unparsed("x2", String.valueOf(box.maxX())),
                    unparsed("z2", String.valueOf(box.maxZ())), unparsed("de", height(box.minY())),
                    unparsed("ate", height(box.maxY())));
            if (subdivision.restricted()) {
                support.send(player, "sub.info.restrito");
            }
            String authorized = subdivision.rules().allowedPlayers().stream()
                    .map(names::of)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .collect(Collectors.joining(", "));
            if (!authorized.isEmpty()) {
                support.send(player, "sub.info.autorizados", unparsed("jogadores", authorized));
            }
        }));
    }

    /** Guarda o nome; os dois cliques com a ferramenta fazem o resto. */
    private void startCreating(Player player, String name) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            Optional<SubdivisionService.Problem> problem = subdivisions.check(claim, name);
            if (problem.isPresent()) {
                refuse(player, problem.get(), claim, name);
                return;
            }
            selections.startSubdivision(player.getUniqueId(), claim.id(), name);
            support.send(player, "sub.criar.como", unparsed("subterreno", name), unparsed("terreno", claim.name()));
        });
    }

    private void rename(Player player, String name) {
        editableHere(player, (claim, subdivision) -> {
            Optional<SubdivisionService.Problem> problem = subdivisions.checkName(claim, name, subdivision);
            if (problem.isPresent()) {
                refuse(player, problem.get(), claim, name);
                return;
            }
            support.whenDone(player, subdivisions.rename(claim, subdivision, name, player.getUniqueId()), ignored ->
                    support.send(player, "sub.renomeado", unparsed("subterreno", name)));
        });
    }

    private void setHeight(Player player, String from, String to) {
        OptionalInt minY = parseHeight(from);
        OptionalInt maxY = parseHeight(to);
        if (minY.isEmpty() || maxY.isEmpty() || minY.getAsInt() > maxY.getAsInt()) {
            support.send(player, "sub.altura.invalida");
            return;
        }
        vacantHere(player, (claim, subdivision) -> {
            Box box = subdivision.box().withHeight(minY.getAsInt(), maxY.getAsInt());
            Optional<SubdivisionService.Problem> problem = subdivisions.checkBox(claim, box, subdivision);
            if (problem.isPresent()) {
                refuse(player, problem.get(), claim, subdivision.name());
                return;
            }
            support.whenDone(player, subdivisions.setHeight(claim, subdivision, box.minY(), box.maxY(),
                    player.getUniqueId()), ignored -> support.send(player, "sub.altura.sucesso",
                    unparsed("subterreno", subdivision.name()), unparsed("de", height(box.minY())),
                    unparsed("ate", height(box.maxY()))));
        });
    }

    private void restrict(Player player, String value) {
        if (!value.equals(CommandSupport.YES) && !value.equals(CommandSupport.NO)) {
            support.sendUsage(player, "/terreno sub restrito <sim|nao>");
            return;
        }
        boolean restricted = value.equals(CommandSupport.YES);
        vacantHere(player, (claim, subdivision) -> support.whenDone(player,
                subdivisions.setRestricted(claim, subdivision, restricted, player.getUniqueId()), ignored ->
                        support.send(player, restricted ? "sub.restrito.ligado" : "sub.restrito.desligado",
                                unparsed("subterreno", subdivision.name()))));
    }

    private void askToDelete(Player player) {
        vacantHere(player, (claim, subdivision) -> {
            deletions.ask(player.getUniqueId(), new Deletion(claim.id(), subdivision.id()));
            support.ask(player, "sub.deletar.confirmar", unparsed("subterreno", subdivision.name()));
        });
    }

    private void delete(Player player) {
        Optional<Deletion> deletion = deletions.take(player.getUniqueId());
        Optional<Claim> claim = deletion.flatMap(d -> claims.byId(d.claim()))
                .filter(c -> support.isAtLeast(player, c, ClaimRole.ADMIN));
        Optional<Subdivision> subdivision = claim.flatMap(c -> c.subdivision(deletion.orElseThrow().subdivision()));
        if (subdivision.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        if (!support.isVacant(player, subdivision.get())) {
            return;
        }
        support.whenDone(player, subdivisions.delete(claim.orElseThrow(), subdivision.get(), player.getUniqueId()),
                ignored -> support.send(player, "sub.deletar.sucesso", unparsed("subterreno", subdivision.get().name())));
    }

    private void refuse(Player player, SubdivisionService.Problem problem, Claim claim, String name) {
        support.send(player, problemKey(problem), unparsed("subterreno", name),
                unparsed("maximo", Settings.Level.text(settings.get().limits(claim).maxSubdivisions())));
    }

    /** A mensagem que explica o problema. Aceita {@code <subterreno>} e {@code <maximo>}. */
    public static String problemKey(SubdivisionService.Problem problem) {
        return switch (problem) {
            case OUTSIDE -> "sub.problema.fora";
            case OVERLAPS -> "sub.problema.sobreposicao";
            case TOO_MANY -> "sub.problema.quantidade";
            case INVALID_NAME -> "terreno.nome.invalido";
            case NAME_TAKEN -> "sub.problema.nome";
        };
    }

    private void editableHere(Player player, BiConsumer<Claim, Subdivision> handler) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim ->
                support.subdivisionHere(player, claim).ifPresent(subdivision -> handler.accept(claim, subdivision)));
    }

    /** Um inquilino pagou pelo lugar como ele está, então ninguém o muda durante o contrato. */
    private void vacantHere(Player player, BiConsumer<Claim, Subdivision> handler) {
        editableHere(player, (claim, subdivision) -> {
            if (support.isVacant(player, subdivision)) {
                handler.accept(claim, subdivision);
            }
        });
    }

    private static OptionalInt parseHeight(String text) {
        if (text.equalsIgnoreCase(BOTTOM)) {
            return OptionalInt.of(Box.BOTTOM);
        }
        if (text.equalsIgnoreCase(TOP)) {
            return OptionalInt.of(Box.TOP);
        }
        try {
            return OptionalInt.of(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return OptionalInt.empty();
        }
    }

    private static String height(int y) {
        return y == Box.BOTTOM ? BOTTOM : y == Box.TOP ? TOP : String.valueOf(y);
    }
}
