package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.core.Context;
import br.com.terralix.economy.Handover;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.Payouts;
import br.com.terralix.economy.rental.RentalStorage;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /terreno admin entregas}: o que o servidor entregava a um jogador quando caiu. Só uma pessoa pode
 * conferir se chegou, e só ela encerra o caso ou manda entregar de novo.
 */
public final class DeliveryCommands implements CommandGroup {

    /** O que uma pessoa viu: a resposta dela vale só para isto. */
    private record Shown(UUID target, Handover.Review review) {
    }

    private final Confirmations<Shown> shown = new Confirmations<>(Duration.ofMinutes(5));
    private final CommandSupport support;
    private final Context context;
    private final Payouts payouts;
    private final RentalStorage storage;
    private final Payments payments;

    public DeliveryCommands(CommandSupport support, Context context, Payouts payouts, RentalStorage storage, Payments payments) {
        this.support = support;
        this.context = context;
        this.payouts = payouts;
        this.storage = storage;
        this.payments = payments;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSender>> adminNodes() {
        return List.of(action("entregas", Permissions.ADMIN_EDIT, support.usage("/terreno admin entregas <jogador>"))
                .then(answer("chegou", true))
                .then(answer("confirmar", false))
                .then(support.playerName().executes(support.run((p, c) -> show(p, getString(c, "jogador"))))));
    }

    /** Itens e dinheiro têm respostas separadas: um pode ter chegado sem o outro. */
    private LiteralArgumentBuilder<CommandSender> answer(String name, boolean arrived) {
        return action(name, Permissions.ADMIN_EDIT, support.usage("/terreno admin entregas " + name + " itens|dinheiro"))
                .then(action("itens", Permissions.ADMIN_EDIT, support.player(p -> answer(p, true, arrived))))
                .then(action("dinheiro", Permissions.ADMIN_EDIT, support.player(p -> answer(p, false, arrived))));
    }

    private void show(Player player, String name) {
        support.target(player, name, List.of()).ifPresent(target ->
                support.whenDone(player, context.read(connection -> Handover.inReview(connection, target)), found -> {
                    TagResolver about = about(target, found);
                    if (found.isEmpty()) {
                        support.send(player, "admin.entregas.vazio", about);
                        return;
                    }
                    shown.ask(player.getUniqueId(), new Shown(target, found));
                    support.send(player, "admin.entregas.conferir", about);
                    if (!found.items().isEmpty()) {
                        support.send(player, "admin.entregas.itens", about);
                    }
                    if (!found.payments().isEmpty()) {
                        support.send(player, "admin.entregas.dinheiro", about);
                    }
                }));
    }

    private void answer(Player player, boolean items, boolean arrived) {
        Shown seen = shown.take(player.getUniqueId()).orElse(null);
        if (seen == null) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        UUID target = seen.target();
        Handover.Review chosen = items ? seen.review().onlyItems() : seen.review().onlyMoney();
        Handover.Review rest = items ? seen.review().onlyMoney() : seen.review().onlyItems();
        if (!rest.isEmpty()) {
            shown.ask(player.getUniqueId(), new Shown(target, rest));
        }
        if (chosen.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        support.whenDone(player, context.write(connection ->
                Handover.answer(connection, target, chosen, arrived, player.getUniqueId())), changed -> {
                    storage.answered(target, changed.items().size(), arrived);
                    if (!arrived) {
                        payouts.deliver();
                    }
                    support.send(player, changed.isEmpty() ? "admin.entregas.vazio" : "admin.entregas."
                            + (items ? "itens-" : "dinheiro-") + (arrived ? "chegou" : "de-novo"), about(target, changed));
                });
    }

    private TagResolver about(UUID target, Handover.Review review) {
        return TagResolver.resolver(unparsed("jogador", support.name(target)),
                unparsed("quantidade", String.valueOf(review.items().size())),
                unparsed("pagamentos", String.valueOf(review.payments().size())),
                unparsed("valor", payments.format(review.money())));
    }
}
