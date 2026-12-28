package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.config.Messages;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.social.visit.ClaimDirectory;
import br.com.terralix.social.visit.ClaimDirectory.Order;
import br.com.terralix.social.visit.ClaimStats;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.social.visit.VisitTravel;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Conhecer os terrenos dos outros: visitar, procurar, guardar nos favoritos e avaliar. */
public final class VisitCommands implements CommandGroup {

    private static final List<String> FILTERS = List.of("nome", "dono", "categoria", "ordem");
    private static final int MAX_COMMENT_LENGTH = 150;
    private static final int RATINGS_SHOWN = 10;

    private final CommandSupport support;
    private final Context context;
    private final VisitBook book;
    private final VisitTravel travel;
    private final ClaimDirectory directory;
    private final ReputationService reputation;

    public VisitCommands(CommandSupport support, Context context, VisitBook book, VisitTravel travel,
                         ClaimDirectory directory, ReputationService reputation) {
        this.support = support;
        this.context = context;
        this.book = book;
        this.travel = travel;
        this.directory = directory;
        this.reputation = reputation;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("visitar", Permissions.VISIT, player(p -> central(p, "")))
                        .then(claimName().executes(run((p, c) -> choose(p, getString(c, "terreno"), "/terreno visitar ",
                                claim -> travel.visit(p, claim))))),
                action("visita", Permissions.VISIT, support.usage("/terreno visita <aceitar|recusar> <jogador> <número do terreno>"))
                        .then(answer("aceitar", true)).then(answer("recusar", false)),
                action("central", Permissions.VISIT, player(p -> central(p, "")))
                        .then(Filters.argument(FILTERS, VisitCommands::options).executes(run(
                                (p, c) -> central(p, getString(c, "filtros"))))),
                action("favoritos", Permissions.VISIT, player(p -> favorites(p, 1)))
                        .then(argument("pagina", integer(1)).executes(run((p, c) -> favorites(p, getInteger(c, "pagina"))))),
                action("favorito", Permissions.VISIT, player(p -> favorites(p, 1)))
                        .then(favorite("adicionar", true)).then(favorite("remover", false)),
                action("avaliar", Permissions.VISIT, support.usage("/terreno avaliar <1 a 5> [comentário]"))
                        .then(argument("nota", integer(1, 5)).executes(run((p, c) -> rate(p, getInteger(c, "nota"), "")))
                                .then(argument("comentario", greedyString()).executes(run(
                                        (p, c) -> rate(p, getInteger(c, "nota"), getString(c, "comentario").strip()))))),
                action("avaliacoes", Permissions.VISIT, player(this::ratings)));
    }

    /** Só segue com o módulo ligado e os favoritos já lidos. */
    private Consumer<CommandSender> player(Consumer<Player> handler) {
        return support.player(VisitBook.MODULE, player -> {
            if (book.isLoaded(player.getUniqueId())) {
                handler.accept(player);
            } else {
                support.send(player, "carregando");
            }
        });
    }

    private Command<CommandSourceStack> run(BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return context -> {
            player(p -> handler.accept(p, context)).accept(context.getSource().getSender());
            return Command.SINGLE_SUCCESS;
        };
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> claimName() {
        return claimName(directory);
    }

    /** O nome ou o número de um terreno que a pessoa pode conhecer. */
    static RequiredArgumentBuilder<CommandSourceStack, String> claimName(ClaimDirectory directory) {
        return argument("terreno", greedyString()).suggests((context, builder) -> {
            if (context.getSource().getSender() instanceof Player player) {
                directory.names(player).stream().filter(name -> CommandSupport.startsWith(name, builder.getRemaining()))
                        .limit(50).forEach(builder::suggest);
            }
            return builder.buildFuture();
        });
    }

    private void choose(Player player, String text, String command, Consumer<Claim> handler) {
        choose(support, directory, player, text, command, handler);
    }

    /** Segue com o terreno que o texto indica. Se há mais de um, mostra todos para o jogador escolher. */
    static void choose(CommandSupport support, ClaimDirectory directory, Player player, String text, String command,
                       Consumer<Claim> handler) {
        List<Claim> found = directory.find(player, text.strip());
        if (found.isEmpty()) {
            support.send(player, "visita.inexistente", unparsed("terreno", text));
        } else if (found.size() == 1) {
            handler.accept(found.getFirst());
        } else {
            support.send(player, "visita.varios", unparsed("terreno", text));
            found.stream().limit(CommandSupport.PAGE_SIZE).forEach(claim -> support.messages().deliver(player, support.text("visita.opcao",
                    unparsed("terreno", claim.name()), unparsed("dono", support.name(claim.owner())),
                    unparsed("onde", support.where(claim))).clickEvent(ClickEvent.runCommand(command + "#" + claim.id()))));
        }
    }

    // Central

    private static Collection<String> options(String filter) {
        return switch (filter) {
            case "categoria" -> Arrays.stream(Category.values()).map(Category::id).toList();
            case "ordem" -> Arrays.stream(Order.values()).map(Order::id).toList();
            default -> List.of();
        };
    }

    private void central(Player player, String text) {
        Optional<Filters> filters = Filters.parse(text, FILTERS);
        Optional<ClaimDirectory.Query> query = filters.flatMap(VisitCommands::query);
        if (query.isEmpty()) {
            support.sendUsage(player, "/terreno central [nome:texto] [dono:nome] [categoria:nome] [ordem:populares|visitas|notas|novos|nome]");
            return;
        }
        List<Claim> found = directory.search(query.get());
        if (found.isEmpty()) {
            support.send(player, "central.vazia");
            return;
        }
        support.sendList(player, found, filters.get().page(), "central.titulo",
                page -> "/terreno central " + filters.get().atPage(page), claim -> line(player, claim));
    }

    private static Optional<ClaimDirectory.Query> query(Filters filters) {
        Optional<Category> category = filters.get("categoria").flatMap(Category::byId);
        Optional<Order> order = filters.get("ordem").map(Order::byId).orElse(Optional.of(Order.POPULARES));
        if (order.isEmpty() || category.isEmpty() && filters.get("categoria").isPresent()) {
            return Optional.empty();
        }
        return Optional.of(new ClaimDirectory.Query(filters.get("nome").orElse(""), filters.get("dono").orElse(""),
                category.orElse(null), order.get()));
    }

    private void line(Player player, Claim claim) {
        ClaimStats stats = book.stats(claim);
        Category category = claim.visiting().category();
        support.messages().deliver(player, support.text(stats.ratings() == 0 ? "central.linha" : "central.linha-avaliada",
                unparsed("terreno", claim.name()), unparsed("dono", support.name(claim.owner())),
                component("categoria", support.text(category == null ? "categoria.nenhuma" : "categoria." + category.id())),
                unparsed("visitantes", String.valueOf(stats.visitors())), unparsed("visitas", String.valueOf(stats.visits())),
                unparsed("favoritos", String.valueOf(stats.favorites())), unparsed("nota", CommandSupport.stars(stats.average())),
                unparsed("descricao", claim.description()))
                .clickEvent(ClickEvent.runCommand("/terreno visitar #" + claim.id())));
    }

    private LiteralArgumentBuilder<CommandSourceStack> answer(String name, boolean accepted) {
        return action(name, Permissions.VISIT, support.usage("/terreno visita " + name + " <jogador> <número do terreno>"))
                .then(support.playerName().then(argument("terreno", longArg(1)).executes(run((player, c) ->
                        context.claims().byId(getLong(c, "terreno"))
                                .filter(claim -> support.isAtLeast(player, claim, ClaimRole.MODERATOR)).ifPresentOrElse(
                                        claim -> travel.answer(player, getString(c, "jogador"), claim, accepted),
                                        () -> support.send(player, "visita.pedido.inexistente"))))));
    }

    // Favoritos

    private LiteralArgumentBuilder<CommandSourceStack> favorite(String name, boolean favorite) {
        String command = "/terreno favorito " + name + " ";
        return action(name, Permissions.VISIT, player(p -> support.claimHere(p).ifPresent(claim -> setFavorite(p, claim, favorite))))
                .then(claimName().executes(run((p, c) -> choose(p, getString(c, "terreno"), command,
                        claim -> setFavorite(p, claim, favorite)))));
    }

    private void setFavorite(Player player, Claim claim, boolean favorite) {
        if (book.isFavorite(player.getUniqueId(), claim) == favorite) {
            support.send(player, favorite ? "favorito.ja-tem" : "favorito.nao-tem", unparsed("terreno", claim.name()));
            return;
        }
        support.whenDone(player, book.setFavorite(player.getUniqueId(), claim, favorite), ignored ->
                support.send(player, favorite ? "favorito.adicionado" : "favorito.removido", unparsed("terreno", claim.name())));
    }

    private void favorites(Player player, int page) {
        List<Claim> favorites = book.favorites(player.getUniqueId());
        if (favorites.isEmpty()) {
            support.send(player, "favorito.vazio");
            return;
        }
        support.sendList(player, favorites, page, "favorito.titulo", target -> "/terreno favoritos " + target,
                claim -> line(player, claim));
    }

    // Avaliações

    private void rate(Player player, int stars, String comment) {
        if (comment.length() > MAX_COMMENT_LENGTH) {
            support.send(player, "avaliacao.longa", unparsed("maximo", String.valueOf(MAX_COMMENT_LENGTH)));
            return;
        }
        support.claimHere(player).ifPresent(claim -> {
            UUID id = player.getUniqueId();
            if (claim.roleOf(id) != ClaimRole.VISITOR) {
                support.send(player, "avaliacao.propria");
                return;
            }
            support.whenDone(player, book.rate(id, claim, stars, comment), rated -> {
                if (rated.isEmpty()) {
                    support.send(player, "avaliacao.sem-visita");
                    return;
                }
                support.send(player, "avaliacao.feita", unparsed("terreno", claim.name()), unparsed("nota", String.valueOf(stars)));
                if (context.isActive(ReputationService.MODULE)) {
                    reputation.rated(claim.owner(), claim.id(), stars, id);
                }
                if (rated.get()) {
                    context.activities().record(Activity.CLAIM_RATED, id, claim.owner());
                }
            });
        });
    }

    private void ratings(Player player) {
        support.claimHere(player).ifPresent(claim -> support.whenDone(player, book.ratings(claim, RATINGS_SHOWN), ratings -> {
            if (ratings.isEmpty()) {
                support.send(player, "avaliacao.nenhuma", unparsed("terreno", claim.name()));
                return;
            }
            ClaimStats stats = book.stats(claim);
            support.send(player, "avaliacao.titulo", unparsed("terreno", claim.name()),
                    unparsed("nota", CommandSupport.stars(stats.average())), unparsed("quantidade", String.valueOf(stats.ratings())));
            ratings.forEach(rating -> support.send(player, "avaliacao.linha", unparsed("jogador", support.name(rating.player())),
                    unparsed("estrelas", "★".repeat(rating.stars()) + "☆".repeat(5 - rating.stars())),
                    unparsed("comentario", rating.comment()), unparsed("data", CommandSupport.date(rating.when()))));
        }));
    }
}
