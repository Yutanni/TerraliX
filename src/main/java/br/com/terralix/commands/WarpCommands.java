package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg;
import static com.mojang.brigadier.arguments.DoubleArgumentType.getDouble;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.economy.EconomyGateway;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.teleport.home.HomeService;
import br.com.terralix.teleport.warp.Warp;
import br.com.terralix.teleport.warp.WarpService;
import br.com.terralix.teleport.warp.WarpsModule;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Place;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Os warps: {@code /warp} para todos e {@code /warpadmin} para a administração. */
public final class WarpCommands implements CommandGroup {

    private static final int MAX_DESCRIPTION_LENGTH = 100;
    private static final Pattern PERMISSION = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private final CommandSupport support;
    private final WarpService warps;
    private final TeleportService teleports;
    private final EconomyGateway economy;

    public WarpCommands(CommandSupport support, WarpService warps, TeleportService teleports, EconomyGateway economy) {
        this.support = support;
        this.warps = warps;
        this.teleports = teleports;
        this.economy = economy;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(
                action("warp", Permissions.WARP, support.player(WarpsModule.ID, this::list))
                        .then(warpName(false).executes(support.run(WarpsModule.ID, (p, c) -> go(p, getString(c, "warp"))))),
                action("warps", Permissions.WARP, support.player(WarpsModule.ID, this::list)),
                adminNode());
    }

    private LiteralArgumentBuilder<CommandSourceStack> adminNode() {
        return action("warpadmin", Permissions.ADMIN_WARP, support.usage(
                "/warpadmin <criar|excluir|local|descricao|icone|permissao|custo|espera> <warp>"))
                .then(literal("criar").then(argument("warp", word()).executes(support.run(WarpsModule.ID,
                        (p, c) -> create(p, getString(c, "warp"))))))
                .then(literal("excluir").then(warpName(true).executes(edit((p, w, c) ->
                        support.whenDone(p, warps.delete(w, p.getUniqueId()), done(p, "warp.excluido", w))))))
                .then(literal("local").then(warpName(true).executes(edit((p, w, c) ->
                        support.whenDone(p, warps.move(w, Place.of(p.getLocation()), p.getUniqueId()), done(p, "warp.movido", w))))))
                .then(literal("icone").then(warpName(true).executes(edit((p, w, c) -> setIcon(p, w)))))
                .then(literal("descricao").then(warpName(true).executes(edit((p, w, c) -> describe(p, w, "")))
                        .then(argument("texto", greedyString()).executes(edit(
                                (p, w, c) -> describe(p, w, getString(c, "texto").strip()))))))
                .then(literal("permissao").then(warpName(true).executes(edit((p, w, c) -> setPermission(p, w, null)))
                        .then(argument("permissao", word()).executes(edit(
                                (p, w, c) -> setPermission(p, w, getString(c, "permissao")))))))
                .then(literal("custo").then(warpName(true).then(argument("valor", doubleArg(0, 1e12)).executes(edit(
                        (p, w, c) -> support.whenDone(p, warps.setCost(w, getDouble(c, "valor"), p.getUniqueId()), ignored ->
                                support.send(p, "warp.custo", unparsed("warp", w.name()),
                                        unparsed("preco", economy.format(getDouble(c, "valor"))))))))))
                .then(literal("espera").then(warpName(true).then(argument("segundos", integer(0, 604_800)).executes(edit(
                        (p, w, c) -> support.whenDone(p, warps.setCooldown(w, Duration.ofSeconds(getInteger(c, "segundos")),
                                p.getUniqueId()), ignored -> support.send(p, "warp.espera", unparsed("warp", w.name()),
                                unparsed("tempo", Durations.text(Duration.ofSeconds(getInteger(c, "segundos")))))))))));
    }

    private interface Edit {

        void run(Player player, Warp warp, CommandContext<CommandSourceStack> context);
    }

    private Command<CommandSourceStack> edit(Edit edit) {
        return support.run(WarpsModule.ID, (player, context) ->
                find(player, getString(context, "warp")).ifPresent(warp -> edit.run(player, warp, context)));
    }

    private Consumer<Void> done(Player player, String key, Warp warp) {
        return ignored -> support.send(player, key, unparsed("warp", warp.name()));
    }

    /** @param all se sugere também os que a pessoa não pode usar */
    private RequiredArgumentBuilder<CommandSourceStack, String> warpName(boolean all) {
        return argument("warp", word()).suggests((context, builder) -> {
            List<Warp> options = all ? warps.all() : warps.openTo(context.getSource().getSender());
            options.stream().map(Warp::name).filter(name -> CommandSupport.startsWith(name, builder.getRemaining()))
                    .forEach(builder::suggest);
            return builder.buildFuture();
        });
    }

    private Optional<Warp> find(Player player, String name) {
        Optional<Warp> warp = warps.find(name);
        if (warp.isEmpty()) {
            support.send(player, "warp.inexistente", unparsed("warp", name));
        }
        return warp;
    }

    private void list(Player player) {
        List<Warp> open = warps.openTo(player);
        support.send(player, open.isEmpty() ? "warp.nenhum" : "warp.titulo");
        for (Warp warp : open) {
            support.send(player, warp.cost() > 0 ? "warp.linha-paga" : "warp.linha", unparsed("warp", warp.name()),
                    unparsed("descricao", warp.description()), unparsed("preco", economy.format(warp.cost())));
        }
    }

    private void go(Player player, String name) {
        find(player, name).ifPresent(warp -> {
            if (!warp.isOpenTo(player)) {
                support.send(player, "warp.sem-permissao", unparsed("warp", warp.name()));
                return;
            }
            boolean ownCooldown = warp.cooldown().isPositive();
            teleports.start(player, Trip.to(TeleportKind.WARP, () -> warp.place().in(player.getServer()))
                    .costing(warp.cost())
                    .withCooldown(ownCooldown ? "warp:" + warp.id() : TeleportKind.WARP.id(),
                            ownCooldown ? warp.cooldown() : null)
                    .then(() -> support.send(player, "warp.chegou", unparsed("warp", warp.name()))));
        });
    }

    private void create(Player player, String name) {
        if (!HomeService.isValidName(name)) {
            support.send(player, "home.nome-invalido");
        } else if (warps.find(name).isPresent()) {
            support.send(player, "warp.repetido", unparsed("warp", name));
        } else {
            support.whenDone(player, warps.create(name, Place.of(player.getLocation()), player.getUniqueId()), warp ->
                    support.send(player, "warp.criado", unparsed("warp", warp.name())));
        }
    }

    private void describe(Player player, Warp warp, String text) {
        if (text.length() > MAX_DESCRIPTION_LENGTH) {
            support.send(player, "home.descricao-longa", unparsed("maximo", String.valueOf(MAX_DESCRIPTION_LENGTH)));
            return;
        }
        support.whenDone(player, warps.describe(warp, text, player.getUniqueId()), done(player, "warp.alterado", warp));
    }

    private void setIcon(Player player, Warp warp) {
        Material item = player.getInventory().getItemInMainHand().getType();
        if (item.isAir()) {
            support.send(player, "warp.sem-item");
            return;
        }
        support.whenDone(player, warps.setIcon(warp, item, player.getUniqueId()), done(player, "warp.alterado", warp));
    }

    private void setPermission(Player player, Warp warp, @Nullable String permission) {
        if (permission != null && !PERMISSION.matcher(permission).matches()) {
            support.send(player, "warp.permissao-invalida");
            return;
        }
        support.whenDone(player, warps.setPermission(warp, permission, player.getUniqueId()), done(player,
                permission == null ? "warp.aberto" : "warp.fechado", warp));
    }
}
