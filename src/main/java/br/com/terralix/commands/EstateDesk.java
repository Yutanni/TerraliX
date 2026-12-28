package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg;
import static com.mojang.brigadier.arguments.DoubleArgumentType.getDouble;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.Listing;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.realestate.Problem;
import br.com.terralix.utils.Money;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;

/** O que os comandos da imobiliária têm em comum: argumentos, confirmação e as recusas. */
final class EstateDesk {

    static final String ROOT = "/terreno imobiliaria ";

    private static final double MAX_TYPED = 1e12;

    final CommandSupport support;
    final Context context;
    final Estate estate;
    final Payments payments;
    final EstateText text;
    /** O que cada um precisa confirmar. A ação confere tudo de novo, porque algo pode ter mudado. */
    private final Confirmations<Runnable> requests = new Confirmations<>(Duration.ofSeconds(60));

    EstateDesk(CommandSupport support, Context context, Estate estate, Payments payments, EstateText text) {
        this.support = support;
        this.context = context;
        this.estate = estate;
        this.payments = payments;
        this.text = text;
    }

    EstateSettings settings() {
        return context.settings().get().estate();
    }

    void send(Player player, String key, TagResolver... placeholders) {
        support.send(player, "imobiliaria." + key, placeholders);
    }

    // Peças da árvore

    LiteralArgumentBuilder<CommandSourceStack> node(String name, Consumer<Player> handler) {
        return node(name, Permissions.ESTATE, handler);
    }

    LiteralArgumentBuilder<CommandSourceStack> node(String name, String permission, Consumer<Player> handler) {
        return action(name, permission, support.player(Estate.MODULE, handler));
    }

    /** Uma lista com páginas, que sem argumentos mostra a primeira. */
    LiteralArgumentBuilder<CommandSourceStack> pages(String name, BiConsumer<Player, Integer> handler) {
        return node(name, player -> handler.accept(player, 1)).then(argument("pagina", integer(1))
                .executes(run((player, c) -> handler.accept(player, getInteger(c, "pagina")))));
    }

    /** Um subcomando que sem argumentos só explica como se usa. */
    LiteralArgumentBuilder<CommandSourceStack> usage(String name, String arguments) {
        return usage(name, Permissions.ESTATE, arguments);
    }

    LiteralArgumentBuilder<CommandSourceStack> usage(String name, String permission, String arguments) {
        return action(name, permission, support.usage(ROOT + name + " " + arguments));
    }

    Command<CommandSourceStack> run(BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return support.run(Estate.MODULE, handler);
    }

    /** O número de um terreno, de uma proposta ou de uma venda. */
    static RequiredArgumentBuilder<CommandSourceStack, Long> number(String name) {
        return argument(name, longArg(1));
    }

    static RequiredArgumentBuilder<CommandSourceStack, Double> amount(String name) {
        return argument(name, doubleArg(0, MAX_TYPED));
    }

    static double amount(CommandContext<CommandSourceStack> arguments, String name) {
        return Money.cents(getDouble(arguments, name));
    }

    ArgumentBuilder<CommandSourceStack, ?> yesOrNo(BiConsumer<Player, Boolean> handler) {
        return choice("valor", List.of(CommandSupport.YES, CommandSupport.NO)).executes(run((player, c) -> {
            String value = getString(c, "valor");
            if (value.equals(CommandSupport.YES) || value.equals(CommandSupport.NO)) {
                handler.accept(player, value.equals(CommandSupport.YES));
            } else {
                support.send(player, "aluguel.sim-ou-nao");
            }
        }));
    }

    /** Um anúncio escolhido pelo número do terreno. */
    ArgumentBuilder<CommandSourceStack, RequiredArgumentBuilder<CommandSourceStack, Long>> offer(
            BiConsumer<Player, Offer> handler) {
        return number("id").executes(run((p, c) -> withOffer(p, getLong(c, "id"), offer -> handler.accept(p, offer))));
    }

    void withOffer(Player player, long id, Consumer<Offer> handler) {
        estate.listings().offer(id).ifPresentOrElse(handler, () -> refuse(player, Problem.NOT_LISTED));
    }

    // Confirmação

    /** Pergunta com {@code key} e guarda o que fazer se a pessoa confirmar. */
    void ask(Player player, Runnable request, String key, TagResolver... placeholders) {
        requests.ask(player.getUniqueId(), request);
        support.ask(player, "imobiliaria." + key, placeholders);
    }

    void confirm(Player player) {
        requests.take(player.getUniqueId()).ifPresentOrElse(Runnable::run, () -> support.send(player, "nada-a-confirmar"));
    }

    // Verificações. Quando devolvem falso ou vazio, a pessoa já foi avisada do motivo.

    void refuse(Player player, Problem problem) {
        EstateSettings settings = settings();
        send(player, "problema." + problem.id(), unparsed("anuncios", String.valueOf(settings.listingsPerPlayer())),
                unparsed("propostas", String.valueOf(settings.proposalsPerPlayer())),
                unparsed("divida", text.money(estate.taxes().debt(player.getUniqueId()))));
    }

    boolean allowed(Player player, Optional<Problem> problem) {
        problem.ifPresent(p -> refuse(player, p));
        return problem.isEmpty();
    }

    boolean isPrice(Player player, double price) {
        boolean valid = price > 0 && price <= settings().maxPrice();
        if (!valid) {
            send(player, "preco-invalido", unparsed("maximo", text.money(settings().maxPrice())));
        }
        return valid;
    }

    /** O terreno em que a pessoa está, se for dela. */
    Optional<Claim> claimToSell(Player player) {
        return support.claimHere(player).filter(claim -> sells(player, claim));
    }

    boolean sells(Player player, Claim claim) {
        boolean owner = claim.isOwnedBy(player.getUniqueId());
        if (!owner) {
            send(player, "so-o-dono");
        }
        return owner;
    }

    /** O anúncio do terreno em que a pessoa está, para mudar algo nele. */
    void withOwnListing(Player player, BiConsumer<Claim, Listing> handler) {
        claimToSell(player).ifPresent(claim -> estate.listings().of(claim).ifPresentOrElse(
                listing -> handler.accept(claim, listing), () -> refuse(player, Problem.NOT_LISTED)));
    }
}
