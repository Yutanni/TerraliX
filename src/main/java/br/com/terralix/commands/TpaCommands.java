package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.Settings;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.players.Preference;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportModule;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.teleport.tpa.TpaRequest;
import br.com.terralix.teleport.tpa.TpaService;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Pedidos de teleporte entre jogadores. */
public final class TpaCommands implements CommandGroup {

    private final CommandSupport support;
    private final TpaService requests;
    private final TeleportService teleports;
    private final PlayerSettings settings;
    private final PlayerNames names;
    private final Supplier<Settings> config;

    public TpaCommands(CommandSupport support, TpaService requests, TeleportService teleports, PlayerSettings settings,
                       PlayerNames names, Supplier<Settings> config) {
        this.support = support;
        this.requests = requests;
        this.teleports = teleports;
        this.settings = settings;
        this.names = names;
        this.config = config;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(
                action("tpa", Permissions.TPA, support.usage("/tpa <jogador>"))
                        .then(support.playerName().executes(run((p, name) -> ask(p, name, false)))),
                action("tpahere", Permissions.TPA_HERE, support.usage("/tpahere <jogador>"))
                        .then(support.playerName().executes(run((p, name) -> ask(p, name, true)))),
                action("tpaccept", Permissions.TPA, support.player(TeleportModule.ID, p -> answer(p, null, true)))
                        .then(support.playerName().executes(run((p, name) -> answer(p, name, true)))),
                action("tpdeny", Permissions.TPA, support.player(TeleportModule.ID, p -> answer(p, null, false)))
                        .then(support.playerName().executes(run((p, name) -> answer(p, name, false)))),
                action("tpcancel", Permissions.TPA, support.player(TeleportModule.ID, this::cancel)),
                action("tpblock", Permissions.TPA, support.player(TeleportModule.ID, this::listBlocked))
                        .then(support.playerName().executes(run(this::toggleBlock))),
                action("tptoggle", Permissions.TPA, support.player(TeleportModule.ID, this::toggle)));
    }

    private Command<CommandSourceStack> run(BiConsumer<Player, String> handler) {
        return support.run(TeleportModule.ID, (player, context) -> handler.accept(player, getString(context, "jogador")));
    }

    private void ask(Player player, String name, boolean here) {
        Player target = player.getServer().getPlayerExact(name);
        if (target == null || !player.canSee(target)) {
            support.send(player, "jogador-fora", unparsed("jogador", name));
            return;
        }
        Optional<TpaService.Problem> problem = requests.check(player.getUniqueId(), target.getUniqueId());
        if (problem.isPresent()) {
            support.send(player, "tpa.problema." + switch (problem.get()) {
                case SELF -> "voce-mesmo";
                // Quem foi bloqueado não fica sabendo.
                case BLOCKED, NOT_ACCEPTING -> "nao-recebe";
                case DUPLICATED -> "repetido";
            }, unparsed("jogador", target.getName()));
            return;
        }
        requests.create(player.getUniqueId(), target.getUniqueId(), here);
        String seconds = String.valueOf(config.get().teleport().requestExpiration().toSeconds());
        support.send(player, "tpa.enviado", unparsed("jogador", target.getName()), unparsed("segundos", seconds));
        support.send(target, here ? "tpa.recebido-aqui" : "tpa.recebido", unparsed("jogador", player.getName()),
                unparsed("segundos", seconds),
                component("aceitar", support.text("tpa.botao-aceitar")
                        .clickEvent(ClickEvent.runCommand("/tpaccept " + player.getName()))),
                component("recusar", support.text("tpa.botao-recusar")
                        .clickEvent(ClickEvent.runCommand("/tpdeny " + player.getName()))));
    }

    private void answer(Player player, @Nullable String from, boolean accept) {
        Optional<TpaRequest> found = requests.received(player.getUniqueId()).stream()
                .filter(r -> from == null || names.of(r.requester()).equalsIgnoreCase(from)).findFirst();
        Player requester = found.map(r -> player.getServer().getPlayer(r.requester())).orElse(null);
        if (requester == null) {
            support.send(player, "tpa.nenhum");
            return;
        }
        TpaRequest request = found.orElseThrow();
        requests.resolve(request, accept ? TpaService.Outcome.ACCEPTED : TpaService.Outcome.DENIED);
        if (!accept) {
            support.send(player, "tpa.recusou", unparsed("jogador", requester.getName()));
            support.send(requester, "tpa.foi-recusado", unparsed("jogador", player.getName()));
            return;
        }
        support.send(player, "tpa.aceitou", unparsed("jogador", requester.getName()));
        support.send(requester, "tpa.foi-aceito", unparsed("jogador", player.getName()));
        Player traveler = request.here() ? player : requester;
        Player host = request.here() ? requester : player;
        teleports.start(traveler, Trip.to(TeleportKind.TPA, () -> host.isOnline() && !host.isDead()
                ? Optional.of(host.getLocation()) : Optional.empty()).hostedBy(host.getUniqueId()));
    }

    /** Desiste dos pedidos sem resposta e de uma espera em andamento. */
    private void cancel(Player player) {
        List<TpaRequest> sent = requests.sent(player.getUniqueId());
        for (TpaRequest request : sent) {
            requests.resolve(request, TpaService.Outcome.CANCELLED);
            Player target = player.getServer().getPlayer(request.target());
            if (target != null) {
                support.send(target, "tpa.foi-cancelado", unparsed("jogador", player.getName()));
            }
        }
        boolean stopped = teleports.cancel(player);
        support.send(player, sent.isEmpty() && !stopped ? "tpa.nada-a-cancelar" : "tpa.cancelou");
    }

    private void toggleBlock(Player player, String name) {
        support.target(player, name, settings.blockedBy(player.getUniqueId())).ifPresent(target -> {
            if (target.equals(player.getUniqueId())) {
                support.send(player, "tpa.problema.voce-mesmo");
                return;
            }
            boolean block = !settings.hasBlocked(player.getUniqueId(), target);
            support.whenDone(player, settings.setBlocked(player.getUniqueId(), target, block), ignored ->
                    support.send(player, block ? "tpa.bloqueou" : "tpa.desbloqueou", unparsed("jogador", names.of(target))));
        });
    }

    private void listBlocked(Player player) {
        Set<UUID> blocked = settings.blockedBy(player.getUniqueId());
        support.send(player, blocked.isEmpty() ? "tpa.sem-bloqueados" : "tpa.bloqueados", unparsed("jogadores",
                blocked.stream().map(names::of).sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "))));
    }

    private void toggle(Player player) {
        boolean on = !settings.isOn(player.getUniqueId(), Preference.TELEPORT_REQUESTS);
        support.whenDone(player, settings.set(player.getUniqueId(), Preference.TELEPORT_REQUESTS, on), ignored ->
                support.send(player, on ? "tpa.recebendo" : "tpa.nao-recebendo"));
    }
}
