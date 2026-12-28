package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Language;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.teleport.home.Home;
import br.com.terralix.teleport.home.HomeService;
import br.com.terralix.teleport.home.HomeTravel;
import br.com.terralix.teleport.home.HomesModule;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** As homes de cada jogador. */
public final class HomeCommands implements CommandGroup {

    private static final int HISTORY_SIZE = 10;

    private final CommandSupport support;
    private final HomeService homes;
    private final HomeTravel travel;
    private final ClaimService claims;
    private final ClaimAccess access;
    private final PlayerNames names;
    private final Supplier<Settings> settings;

    public HomeCommands(CommandSupport support, HomeService homes, HomeTravel travel, ClaimService claims,
                        ClaimAccess access, PlayerNames names, Supplier<Settings> settings) {
        this.support = support;
        this.homes = homes;
        this.travel = travel;
        this.claims = claims;
        this.access = access;
        this.names = names;
        this.settings = settings;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(
                action("sethome", Permissions.HOME, player(p -> set(p, Language.current().homeName())))
                        .then(argument("nome", word()).executes(run((p, c) -> set(p, getString(c, "nome"))))),
                action("home", Permissions.HOME, player(this::goToMain))
                        .then(ownHome().executes(run((p, c) -> go(p, getString(c, "home"))))
                                .then(argument("nome", word()).executes(run(
                                        (p, c) -> goToFriend(p, getString(c, "home"), getString(c, "nome")))))),
                action("delhome", Permissions.HOME, support.usage("/delhome <nome>"))
                        .then(ownHome().executes(withHome(this::delete))),
                action("renamehome", Permissions.HOME, support.usage("/renamehome <antigo> <novo>"))
                        .then(ownHome().then(argument("novo", word()).executes(run(
                                (p, c) -> find(p, getString(c, "home")).ifPresent(h -> rename(p, h, getString(c, "novo"))))))),
                homesNode());
    }

    private LiteralArgumentBuilder<CommandSourceStack> homesNode() {
        return action("homes", Permissions.HOME, player(this::list))
                .then(literal("principal").then(ownHome().executes(withHome(this::makePrimary))))
                .then(literal("descricao").then(ownHome().executes(withHome((p, h) -> describe(p, h, "")))
                        .then(argument("texto", greedyString()).executes(run((p, c) -> find(p, getString(c, "home"))
                                .ifPresent(h -> describe(p, h, getString(c, "texto").strip())))))))
                .then(literal("compartilhar").then(ownHome().then(support.playerName().executes(run(
                        (p, c) -> find(p, getString(c, "home")).ifPresent(h -> share(p, h, getString(c, "jogador"), true)))))))
                .then(literal("descompartilhar").then(ownHome().then(support.playerName().executes(run(
                        (p, c) -> find(p, getString(c, "home")).ifPresent(h -> share(p, h, getString(c, "jogador"), false)))))))
                .then(literal("amigos").executes(run((p, c) -> listShared(p))))
                .then(literal("historico").executes(run((p, c) -> history(p))));
    }

    private Consumer<CommandSender> player(Consumer<Player> handler) {
        return support.player(HomesModule.ID, player -> {
            if (homes.isLoaded(player.getUniqueId())) {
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

    private Command<CommandSourceStack> withHome(BiConsumer<Player, Home> handler) {
        return run((player, context) -> find(player, getString(context, "home")).ifPresent(h -> handler.accept(player, h)));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> ownHome() {
        return argument("home", word()).suggests((context, builder) -> {
            if (context.getSource().getSender() instanceof Player player) {
                homes.of(player.getUniqueId()).stream().map(Home::name)
                        .filter(name -> CommandSupport.startsWith(name, builder.getRemaining())).forEach(builder::suggest);
            }
            return builder.buildFuture();
        });
    }

    private Optional<Home> find(Player player, String name) {
        Optional<Home> home = homes.find(player.getUniqueId(), name);
        if (home.isEmpty()) {
            support.send(player, "home.inexistente", unparsed("home", name));
        }
        return home;
    }

    /** Cria a home ou, se o nome já existe, traz ela para cá. */
    private void set(Player player, String name) {
        Claim claim = claims.at(player.getLocation());
        if (settings.get().teleport().blockedWorlds().contains(player.getWorld().getName())) {
            support.send(player, "teleporte.recusado.mundo");
            return;
        }
        if (claim != null && !settings.get().teleport().intoPrivateClaims() && !access.mayArrive(player, claim, null)) {
            support.send(player, "home.terreno-alheio", unparsed("terreno", claim.name()));
            return;
        }
        Optional<Home> existing = homes.find(player.getUniqueId(), name);
        if (existing.isPresent()) {
            support.whenDone(player, homes.move(existing.get(), player.getLocation()), ignored ->
                    support.send(player, "home.movida", unparsed("home", existing.get().name())));
        } else if (!HomeService.isValidName(name)) {
            support.send(player, "home.nome-invalido");
        } else if (!homes.hasRoom(player)) {
            support.send(player, "home.limite", unparsed("maximo", String.valueOf(homes.limit(player))));
        } else {
            support.whenDone(player, homes.create(player, name), home ->
                    support.send(player, "home.criada", unparsed("home", home.name())));
        }
    }

    private void goToMain(Player player) {
        if (homes.of(player.getUniqueId()).isEmpty()) {
            support.send(player, "home.nenhuma");
            return;
        }
        homes.main(player.getUniqueId()).ifPresentOrElse(home -> travel.go(player, home),
                () -> support.send(player, "home.sem-principal"));
    }

    private void go(Player player, String name) {
        find(player, name).ifPresent(home -> travel.go(player, home));
    }

    private void goToFriend(Player player, String owner, String name) {
        support.whenDone(player, homes.sharedWith(player.getUniqueId()), shared -> shared.stream()
                .filter(home -> names.of(home.owner()).equalsIgnoreCase(owner) && home.name().equalsIgnoreCase(name))
                .findFirst().ifPresentOrElse(home -> travel.go(player, home),
                        () -> support.send(player, "home.nao-compartilhada", unparsed("jogador", owner), unparsed("home", name))));
    }

    private void delete(Player player, Home home) {
        support.whenDone(player, homes.delete(home), ignored ->
                support.send(player, "home.excluida", unparsed("home", home.name())));
    }

    private void rename(Player player, Home home, String name) {
        if (!HomeService.isValidName(name)) {
            support.send(player, "home.nome-invalido");
        } else if (homes.find(player.getUniqueId(), name).filter(other -> other.id() != home.id()).isPresent()) {
            support.send(player, "home.nome-repetido", unparsed("home", name));
        } else {
            support.whenDone(player, homes.rename(home, name), ignored -> support.send(player, "home.renomeada",
                    unparsed("antigo", home.name()), unparsed("home", name)));
        }
    }

    private void makePrimary(Player player, Home home) {
        support.whenDone(player, homes.setPrimary(home), ignored ->
                support.send(player, "home.principal", unparsed("home", home.name())));
    }

    private void describe(Player player, Home home, String text) {
        if (text.length() > HomeService.MAX_DESCRIPTION_LENGTH) {
            support.send(player, "home.descricao-longa", unparsed("maximo", String.valueOf(HomeService.MAX_DESCRIPTION_LENGTH)));
            return;
        }
        support.whenDone(player, homes.describe(home, text), ignored ->
                support.send(player, "home.descrita", unparsed("home", home.name())));
    }

    private void share(Player player, Home home, String name, boolean share) {
        support.target(player, name, home.sharedWith()).ifPresent(target -> {
            if (target.equals(player.getUniqueId()) || home.sharedWith().contains(target) == share) {
                support.send(player, share ? "home.ja-compartilhada" : "home.nao-estava-compartilhada",
                        unparsed("home", home.name()), unparsed("jogador", names.of(target)));
                return;
            }
            support.whenDone(player, homes.share(home, target, share), ignored -> {
                support.send(player, share ? "home.compartilhada" : "home.descompartilhada",
                        unparsed("home", home.name()), unparsed("jogador", names.of(target)));
                Player friend = player.getServer().getPlayer(target);
                if (share && friend != null) {
                    support.send(friend, "home.recebida", unparsed("home", home.name()), unparsed("jogador", player.getName()));
                }
            });
        });
    }

    private void list(Player player) {
        List<Home> own = homes.of(player.getUniqueId());
        if (own.isEmpty()) {
            support.send(player, "home.nenhuma");
            return;
        }
        support.send(player, "home.lista.titulo", unparsed("quantidade", String.valueOf(own.size())),
                unparsed("maximo", String.valueOf(homes.limit(player))));
        for (Home home : own) {
            support.send(player, home.primary() ? "home.lista.principal" : "home.lista.linha", unparsed("home", home.name()),
                    unparsed("lugar", home.place().describe(player.getServer())), unparsed("descricao", home.description()));
        }
    }

    private void listShared(Player player) {
        support.whenDone(player, homes.sharedWith(player.getUniqueId()), shared -> {
            support.send(player, shared.isEmpty() ? "home.amigos.vazio" : "home.amigos.titulo");
            shared.forEach(home -> support.send(player, "home.amigos.linha", unparsed("home", home.name()),
                    unparsed("jogador", names.of(home.owner())), unparsed("descricao", home.description())));
        });
    }

    private void history(Player player) {
        support.whenDone(player, homes.uses(player.getUniqueId(), HISTORY_SIZE), uses -> {
            support.send(player, uses.isEmpty() ? "home.historico.vazio" : "home.historico.titulo");
            uses.forEach(use -> support.send(player, "home.historico.linha", unparsed("home", use.home()),
                    unparsed("jogador", names.of(use.player())), unparsed("data", CommandSupport.date(use.when()))));
        });
    }
}
