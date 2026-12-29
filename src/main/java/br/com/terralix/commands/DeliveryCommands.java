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
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/**
 * {@code /terreno admin entregas}: o que o servidor entregava a um jogador quando caiu. Só uma pessoa pode
 * conferir se chegou, e só ela manda entregar de novo.
 */
public final class DeliveryCommands implements CommandGroup {

    private final Confirmations<UUID> releases = new Confirmations<>(Duration.ofMinutes(5));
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
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(action("entregas", Permissions.ADMIN_EDIT, support.usage("/terreno admin entregas <jogador>"))
                .then(action("confirmar", Permissions.ADMIN_EDIT, support.player(this::release)))
                .then(support.playerName().executes(support.run((p, c) -> show(p, getString(c, "jogador"))))));
    }

    private void show(Player player, String name) {
        support.target(player, name, List.of()).ifPresent(target ->
                support.whenDone(player, context.read(connection -> Handover.inReview(connection, target)), found -> {
                    TagResolver about = about(target, found);
                    if (found.isEmpty()) {
                        support.send(player, "admin.entregas.vazio", about);
                        return;
                    }
                    releases.ask(player.getUniqueId(), target);
                    support.send(player, "admin.entregas.conferir", about);
                }));
    }

    private void release(Player player) {
        releases.take(player.getUniqueId()).ifPresentOrElse(target -> support.whenDone(player,
                context.write(connection -> Handover.release(connection, target, player.getUniqueId())), released -> {
                    storage.released(target, released.stacks());
                    payouts.deliver();
                    support.send(player, released.isEmpty() ? "admin.entregas.vazio" : "admin.entregas.liberou", about(target, released));
                }), () -> support.send(player, "nada-a-confirmar"));
    }

    private TagResolver about(UUID target, Handover.Review review) {
        return TagResolver.resolver(unparsed("jogador", support.name(target)), unparsed("quantidade", String.valueOf(review.stacks())),
                unparsed("valor", payments.format(review.money())));
    }
}
