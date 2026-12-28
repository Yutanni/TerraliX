package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimColor;
import br.com.terralix.claims.Perk;
import br.com.terralix.claims.VisitRules.Mode;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.players.Preference;
import br.com.terralix.teleport.CooldownTracker;
import br.com.terralix.utils.Durations;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.bukkit.entity.Player;

/** Como um terreno aparece para os outros: a cor dos limites e os anúncios. */
public final class PromotionCommands implements CommandGroup {

    /** Módulo que liga os anúncios. */
    public static final String ADVERTISING = "anuncios";

    private static final String NONE = "nenhuma";
    private static final List<String> COLORS = Stream.concat(
            Arrays.stream(ClaimColor.values()).map(ClaimColor::id), Stream.of(NONE)).toList();

    private final Confirmations<Long> ads = new Confirmations<>(Duration.ofSeconds(30));
    private final CooldownTracker cooldowns = new CooldownTracker();
    private final CommandSupport support;
    private final Context context;
    private final Payments payments;

    public PromotionCommands(CommandSupport support, Context context, Payments payments) {
        this.support = support;
        this.context = context;
        this.payments = payments;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("cor", Permissions.CLAIM_EDIT, support.player(p -> support.send(p, "cor.opcoes",
                        unparsed("cores", support.words(COLORS)))))
                        .then(choice("cor", COLORS).executes(support.run((p, c) -> paint(p, getString(c, "cor"))))),
                action("anunciar", Permissions.ADVERTISE, support.player(ADVERTISING, this::askToAdvertise))
                        .then(action("confirmar", Permissions.ADVERTISE, support.player(ADVERTISING, this::advertise))));
    }

    private void paint(Player player, String id) {
        Optional<ClaimColor> color = ClaimColor.byId(id);
        if (color.isEmpty() && !id.equalsIgnoreCase(NONE)) {
            support.send(player, "cor.opcoes", unparsed("cores", support.words(COLORS)));
            return;
        }
        support.claimHere(player, ClaimRole.ADMIN).filter(claim -> color.isEmpty() || support.hasPerk(player, claim, Perk.COLOR))
                .ifPresent(claim -> support.whenDone(player, context.claims().paint(claim,
                        color.map(ClaimColor::id).orElse(null), player.getUniqueId()), ignored -> support.send(player,
                        color.isEmpty() ? "cor.removida" : "cor.mudou", unparsed("terreno", claim.name()), unparsed("cor", support.commandWord(id)))));
    }

    private void askToAdvertise(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            if (mayAdvertise(player, claim)) {
                ads.ask(player.getUniqueId(), claim.id());
                support.ask(player, "anuncio.confirmar", unparsed("terreno", claim.name()),
                        unparsed("preco", payments.format(price())));
            }
        });
    }

    private double price() {
        return payments.price(context.settings().get().social().adPrice());
    }

    private boolean mayAdvertise(Player player, Claim claim) {
        if (!support.hasPerk(player, claim, Perk.ADVERTISEMENT)) {
            return false;
        }
        if (claim.visiting().mode() != Mode.PUBLIC) {
            support.send(player, "anuncio.fechado");
            return false;
        }
        Duration wait = cooldowns.remaining(player.getUniqueId(), ADVERTISING);
        if (wait.isPositive()) {
            support.send(player, "teleporte.recusado.intervalo", unparsed("tempo", Durations.text(wait)));
            return false;
        }
        return payments.canPay(player, price());
    }

    private void advertise(Player player) {
        Optional<Claim> claim = ads.take(player.getUniqueId()).flatMap(context.claims()::byId)
                .filter(c -> support.isAtLeast(player, c, ClaimRole.ADMIN));
        if (claim.isEmpty()) {
            support.send(player, "nada-a-confirmar");
        } else if (mayAdvertise(player, claim.get())) {
            double price = price();
            support.whenDone(player, payments.pay(player.getUniqueId(), price,
                    () -> CompletableFuture.completedFuture(claim.get())), advertised -> {
                        cooldowns.start(player.getUniqueId(), ADVERTISING, context.settings().get().social().adInterval());
                        payments.sendReceipt(player, price);
                        announce(advertised);
                    });
        }
    }

    private void announce(Claim claim) {
        for (Player online : context.server().getOnlinePlayers()) {
            if (context.players().isOn(online.getUniqueId(), Preference.ADVERTISING)) {
                support.send(online, "anuncio.texto", unparsed("terreno", claim.name()),
                        unparsed("dono", support.name(claim.owner())), unparsed("descricao", claim.description()),
                        unparsed("id", String.valueOf(claim.id())));
            }
        }
    }
}
