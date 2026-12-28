package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.core.Context;
import br.com.terralix.players.PlayersModule;
import br.com.terralix.players.Preference;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.social.progress.AchievementService;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.teleport.CooldownTracker;
import br.com.terralix.utils.Durations;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/** O que é de cada jogador: reputação, conquistas, preferências e correio. */
public final class ProfileCommands implements CommandGroup {

    private static final int HISTORY_SIZE = 8;
    private static final String MAIL_COOLDOWN = "correio";

    private final Confirmations<Boolean> clearing = new Confirmations<>(Duration.ofSeconds(30));
    private final CooldownTracker cooldowns = new CooldownTracker();
    private final CommandSupport support;
    private final Context context;
    private final ReputationService reputation;
    private final AchievementService achievements;
    private final MailService mail;

    public ProfileCommands(CommandSupport support, Context context, ReputationService reputation,
                           AchievementService achievements, MailService mail) {
        this.support = support;
        this.context = context;
        this.reputation = reputation;
        this.achievements = achievements;
        this.mail = mail;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        LiteralArgumentBuilder<CommandSourceStack> preferences =
                action("preferencias", Permissions.PROFILE, support.player(PlayersModule.ID, this::preferences));
        for (Preference preference : Preference.values()) {
            preferences.then(action(preference.id(), Permissions.PROFILE, support.player(PlayersModule.ID,
                    p -> togglePreference(p, preference))));
        }
        return List.of(
                action("reputacao", Permissions.PROFILE, support.player(ReputationService.MODULE,
                        p -> reputation(p, p.getUniqueId())))
                        .then(support.playerName().executes(support.run(ReputationService.MODULE, (p, c) ->
                                support.target(p, getString(c, "jogador"), List.of()).ifPresent(t -> reputation(p, t))))),
                action("conquistas", Permissions.PROFILE, support.player(AchievementService.MODULE,
                        p -> achievements(p, p.getUniqueId())))
                        .then(support.playerName().executes(support.run(AchievementService.MODULE, (p, c) ->
                                support.target(p, getString(c, "jogador"), List.of()).ifPresent(t -> achievements(p, t))))),
                preferences);
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(mailAction("correio", this::readMail)
                .then(mailAction("ler", this::readMail))
                .then(mailAction("limpar", this::askToClear).then(mailAction("confirmar", this::clearMail)))
                .then(literal("apagar").then(argument("mensagem", longArg(1)).executes(support.run(MailService.MODULE,
                        (p, c) -> support.whenDone(p, mail.delete(p.getUniqueId(), getLong(c, "mensagem")),
                                ignored -> support.send(p, "correio.apagada"))))))
                .then(action("enviar", Permissions.MAIL, support.usage("/correio enviar <jogador> <texto>"))
                        .then(support.playerName().then(argument("texto", greedyString()).executes(support.run(
                                MailService.MODULE, (p, c) -> sendMail(p, getString(c, "jogador"), getString(c, "texto").strip())))))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> mailAction(String name, Consumer<Player> handler) {
        return action(name, Permissions.MAIL, support.player(MailService.MODULE, handler));
    }

    private void reputation(Player player, UUID target) {
        support.whenDone(player, reputation.total(target), total -> {
            support.send(player, "reputacao.titulo", unparsed("jogador", support.name(target)),
                    unparsed("pontos", String.valueOf(total)), component("titulo", reputation.title(total)));
            support.whenDone(player, reputation.history(target, HISTORY_SIZE), history -> history.forEach(entry ->
                    support.send(player, entry.points() >= 0 ? "reputacao.ganhou" : "reputacao.perdeu",
                            unparsed("pontos", String.valueOf(Math.abs(entry.points()))),
                            component("motivo", support.text("reputacao.motivo." + switch (entry.source()) {
                                case RATING -> "avaliacao";
                                case RENTAL -> "aluguel";
                                case TRADE -> "negociacao";
                                case ACHIEVEMENT -> "conquista";
                                case STAFF -> "administracao";
                            })), unparsed("data", CommandSupport.date(entry.when())))));
        });
    }

    private void achievements(Player player, UUID target) {
        support.whenDone(player, achievements.of(target), all -> {
            support.send(player, "conquista.titulo", unparsed("jogador", support.name(target)),
                    unparsed("quantidade", String.valueOf(all.stream().filter(p -> p.completedAt() != null).count())),
                    unparsed("total", String.valueOf(all.size())));
            all.forEach(progress -> {
                String id = progress.achievement().id();
                support.send(player, progress.completedAt() == null ? "conquista.falta" : "conquista.completa",
                        component("conquista", support.text("conquista.nome." + id)),
                        component("descricao", support.text("conquista.descricao." + id)),
                        unparsed("atual", String.valueOf(Math.min(progress.count(), progress.achievement().goal()))),
                        unparsed("meta", String.valueOf(progress.achievement().goal())));
            });
        });
    }

    private void preferences(Player player) {
        support.send(player, "preferencia.titulo");
        for (Preference preference : Preference.values()) {
            support.send(player, context.players().isOn(player.getUniqueId(), preference)
                            ? "preferencia.ligada" : "preferencia.desligada",
                    component("preferencia", support.text("preferencia.nome." + preference.id())),
                    unparsed("id", preference.id()));
        }
    }

    private void togglePreference(Player player, Preference preference) {
        boolean on = !context.players().isOn(player.getUniqueId(), preference);
        support.whenDone(player, context.players().set(player.getUniqueId(), preference, on), ignored ->
                support.send(player, on ? "preferencia.ligou" : "preferencia.desligou",
                        component("preferencia", support.text("preferencia.nome." + preference.id()))));
    }

    // Correio

    private void readMail(Player player) {
        support.whenDone(player, mail.read(player.getUniqueId()), messages -> {
            support.send(player, messages.isEmpty() ? "correio.vazio" : "correio.titulo",
                    unparsed("quantidade", String.valueOf(messages.size())));
            messages.forEach(message -> {
                UUID from = message.from();
                support.send(player, from == null ? "correio.aviso" : message.read() ? "correio.lida" : "correio.nova",
                        unparsed("jogador", from == null ? "" : support.name(from)), component("texto", MailService.text(message)),
                        unparsed("data", CommandSupport.date(message.sentAt())), unparsed("id", String.valueOf(message.id())));
            });
        });
    }

    private void sendMail(Player player, String name, String text) {
        UUID id = player.getUniqueId();
        if (text.length() > MailService.MAX_LENGTH) {
            support.send(player, "correio.longa", unparsed("maximo", String.valueOf(MailService.MAX_LENGTH)));
            return;
        }
        Duration wait = cooldowns.remaining(id, MAIL_COOLDOWN);
        if (wait.isPositive()) {
            support.send(player, "teleporte.recusado.intervalo", unparsed("tempo", Durations.text(wait)));
            return;
        }
        support.target(player, name, List.of()).ifPresent(target -> {
            if (target.equals(id)) {
                support.send(player, "tpa.problema.voce-mesmo");
                return;
            }
            cooldowns.start(id, MAIL_COOLDOWN, context.settings().get().social().mailInterval());
            support.whenDone(player, mail.send(id, target, text), outcome -> {
                support.send(player, "correio." + switch (outcome) {
                    case SENT -> "enviado";
                    case REFUSED -> "nao-recebe";
                    case MAILBOX_FULL -> "cheio";
                }, unparsed("jogador", support.name(target)));
                Player online = player.getServer().getPlayer(target);
                if (outcome == MailService.Outcome.SENT && online != null) {
                    support.send(online, "correio.chegou", unparsed("jogador", player.getName()));
                }
            });
        });
    }

    private void askToClear(Player player) {
        clearing.ask(player.getUniqueId(), true);
        support.ask(player, "correio.limpar");
    }

    private void clearMail(Player player) {
        if (clearing.take(player.getUniqueId()).isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        support.whenDone(player, mail.clear(player.getUniqueId()), ignored -> support.send(player, "correio.limpo"));
    }
}
