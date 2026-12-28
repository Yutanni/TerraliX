package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.Perk;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.claims.VisitRules.Mode;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.social.visit.ClaimStats;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.social.visit.VisitRulesService;
import br.com.terralix.social.visit.VisitTracker;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Place;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.entity.Player;

/** Como o dono recebe visitas: quem entra, por onde e o que lê ao chegar. */
public final class VisitingCommands implements CommandGroup {

    private static final List<String> MODES = Arrays.stream(Mode.values()).map(Mode::id).toList();
    private static final String NONE = "nenhuma";
    private static final List<String> CATEGORIES = Stream.concat(
            Arrays.stream(Category.values()).map(Category::id), Stream.of(NONE)).toList();

    private final CommandSupport support;
    private final Context context;
    private final VisitRulesService rules;
    private final VisitBook book;
    private final VisitTracker tracker;

    public VisitingCommands(CommandSupport support, Context context, VisitRulesService rules, VisitBook book,
                            VisitTracker tracker) {
        this.support = support;
        this.context = context;
        this.rules = rules;
        this.book = book;
        this.tracker = tracker;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("acesso", Permissions.CLAIM_VISITING, support.usage("/terreno acesso <" + String.join("|", MODES) + ">"))
                        .then(choice("acesso", MODES).executes(run((p, c) -> setMode(p, getString(c, "acesso"))))),
                action("categoria", Permissions.CLAIM_VISITING,
                        support.usage("/terreno categoria <" + String.join("|", CATEGORIES) + ">"))
                        .then(choice("categoria", CATEGORIES).executes(run((p, c) -> setCategory(p, getString(c, "categoria"))))),
                node("boasvindas", p -> setWelcome(p, "")).then(argument("texto", greedyString()).executes(
                        run((p, c) -> setWelcome(p, getString(c, "texto").strip())))),
                node("entrada", this::setEntry).then(node("remover", this::removeEntry)),
                node("bloqueados", this::listBlocked),
                onPlayer("bloquear", this::block, "/terreno bloquear <jogador>"),
                onPlayer("desbloquear", (p, name) -> unlist(p, name, true), "/terreno desbloquear <jogador>"),
                node("convidado", this::listGuests)
                        .then(onPlayer("adicionar", this::addGuest, "/terreno convidado adicionar <jogador>"))
                        .then(onPlayer("remover", (p, name) -> unlist(p, name, false), "/terreno convidado remover <jogador>")),
                node("visitantes", p -> visitors(p, 1)).then(argument("pagina", integer(1)).executes(
                        run((p, c) -> visitors(p, getInteger(c, "pagina"))))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> node(String name, Consumer<Player> handler) {
        return action(name, Permissions.CLAIM_VISITING, support.player(VisitBook.MODULE, handler));
    }

    private LiteralArgumentBuilder<CommandSourceStack> onPlayer(String name, BiConsumer<Player, String> handler, String usage) {
        return action(name, Permissions.CLAIM_VISITING, support.usage(usage))
                .then(support.playerName().executes(run((p, c) -> handler.accept(p, getString(c, "jogador")))));
    }

    private Command<CommandSourceStack> run(BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return support.run(VisitBook.MODULE, handler);
    }

    private void change(Player player, Claim claim, VisitRules changed, String what, Runnable done) {
        support.whenDone(player, rules.change(claim, changed, player.getUniqueId(), what), ignored -> done.run());
    }

    private void setMode(Player player, String id) {
        Optional<Mode> mode = Mode.byId(id);
        if (mode.isEmpty()) {
            support.sendUsage(player, "/terreno acesso <" + String.join("|", MODES) + ">");
            return;
        }
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> change(player, claim,
                claim.visiting().withMode(mode.get()), "acesso=" + mode.get().id(), () ->
                        support.send(player, "acesso.mudou", unparsed("terreno", claim.name()),
                                component("acesso", support.text("acesso.nome." + mode.get().id())))));
    }

    private void setCategory(Player player, String id) {
        Category category = Category.byId(id).orElse(null);
        if (category == null && !id.equalsIgnoreCase(NONE)) {
            support.sendUsage(player, "/terreno categoria <" + String.join("|", CATEGORIES) + ">");
            return;
        }
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> change(player, claim,
                claim.visiting().withCategory(category), "categoria=" + id, () -> support.send(player, "categoria.mudou",
                        unparsed("terreno", claim.name()), component("categoria", support.text("categoria."
                                + (category == null ? NONE : category.id()))))));
    }

    private void setWelcome(Player player, String text) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            if (text.length() > VisitRulesService.MAX_WELCOME_LENGTH) {
                support.send(player, "boasvindas.longa", unparsed("maximo", String.valueOf(VisitRulesService.MAX_WELCOME_LENGTH)));
            } else if (text.isEmpty() || support.hasPerk(player, claim, Perk.WELCOME)) {
                change(player, claim, claim.visiting().withWelcome(text.isEmpty() ? null : text), "boas-vindas=" + text, () ->
                        support.send(player, text.isEmpty() ? "boasvindas.removida" : "boasvindas.mudou",
                                unparsed("texto", text)));
            }
        });
    }

    private void setEntry(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            if (!claim.equals(context.claims().at(player.getLocation()))) {
                support.send(player, "terreno.fora");
                return;
            }
            Place here = Place.of(player.getLocation());
            change(player, claim, claim.visiting().withEntry(here), "entrada=" + here.describe(player.getServer()), () ->
                    support.send(player, "entrada.mudou", unparsed("terreno", claim.name())));
        });
    }

    private void removeEntry(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> change(player, claim,
                claim.visiting().withEntry(null), "entrada removida", () ->
                        support.send(player, "entrada.removida", unparsed("terreno", claim.name()))));
    }

    // Listas de pessoas. O moderador cuida dos visitantes.

    private void block(Player player, String name) {
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim ->
                support.target(player, name, tracker.visitorsAt(claim)).ifPresent(target -> {
                    if (claim.roleOf(target) != ClaimRole.VISITOR) {
                        support.send(player, "bloqueio.e-membro", unparsed("jogador", support.name(target)));
                    } else if (support.isNotTenant(player, claim, target)) {
                        change(player, claim, claim.visiting().withBlocked(target), "bloqueou " + target, () -> {
                            support.send(player, "bloqueio.bloqueou", unparsed("jogador", support.name(target)),
                                    unparsed("terreno", claim.name()));
                            Player online = player.getServer().getPlayer(target);
                            if (online != null) {
                                context.claims().byId(claim.id()).ifPresent(changed -> tracker.eject(online, changed));
                            }
                        });
                    }
                }));
    }

    private void addGuest(Player player, String name) {
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim ->
                support.target(player, name, List.of()).ifPresent(target -> change(player, claim,
                        claim.visiting().withGuest(target), "convidou para visitas " + target, () -> {
                            support.send(player, "convidado.adicionou", unparsed("jogador", support.name(target)),
                                    unparsed("terreno", claim.name()));
                            Player online = player.getServer().getPlayer(target);
                            if (online != null) {
                                support.send(online, "convidado.recebeu", unparsed("jogador", player.getName()),
                                        unparsed("terreno", claim.name()), unparsed("id", String.valueOf(claim.id())));
                            }
                        })));
    }

    private void unlist(Player player, String name, boolean blocked) {
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim -> {
            Set<UUID> listed = blocked ? claim.visiting().blocked() : claim.visiting().guests();
            Optional<UUID> target = listed.stream().filter(id -> support.name(id).equalsIgnoreCase(name)).findFirst();
            if (target.isEmpty()) {
                support.send(player, blocked ? "bloqueio.nao-esta" : "convidado.nao-esta", unparsed("jogador", name));
                return;
            }
            change(player, claim, claim.visiting().without(target.get()),
                    (blocked ? "desbloqueou " : "tirou dos convidados ") + target.get(), () ->
                            support.send(player, blocked ? "bloqueio.desbloqueou" : "convidado.removeu",
                                    unparsed("jogador", support.name(target.get())), unparsed("terreno", claim.name())));
        });
    }

    private void listBlocked(Player player) {
        list(player, "bloqueio", VisitRules::blocked);
    }

    private void listGuests(Player player) {
        list(player, "convidado", VisitRules::guests);
    }

    private void list(Player player, String section, Function<VisitRules, Set<UUID>> list) {
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim -> {
            Set<UUID> players = list.apply(claim.visiting());
            support.send(player, players.isEmpty() ? section + ".vazio" : section + ".lista", unparsed("terreno", claim.name()),
                    unparsed("jogadores", players.stream().map(support::name).sorted(String.CASE_INSENSITIVE_ORDER)
                            .collect(Collectors.joining(", "))));
        });
    }

    private void visitors(Player player, int page) {
        support.claimHere(player, ClaimRole.MODERATOR).ifPresent(claim -> support.whenDone(player,
                book.guests(claim, CommandSupport.PAGE_SIZE + 1, (page - 1) * CommandSupport.PAGE_SIZE), found -> {
                    ClaimStats stats = book.stats(claim);
                    support.send(player, found.isEmpty() ? "visitantes.vazio" : "visitantes.titulo",
                            unparsed("terreno", claim.name()), unparsed("visitas", String.valueOf(stats.visits())),
                            unparsed("visitantes", String.valueOf(stats.visitors())));
                    found.stream().limit(CommandSupport.PAGE_SIZE).forEach(guest -> support.send(player, "visitantes.linha",
                            unparsed("jogador", support.name(guest.player())), unparsed("visitas", String.valueOf(guest.visits())),
                            unparsed("data", CommandSupport.date(guest.lastVisit())),
                            unparsed("tempo", Durations.text(guest.total()))));
                    support.sendPages(player, page, found.size() > CommandSupport.PAGE_SIZE ? page + 1 : page,
                            target -> "/terreno visitantes " + target);
                }));
    }
}
