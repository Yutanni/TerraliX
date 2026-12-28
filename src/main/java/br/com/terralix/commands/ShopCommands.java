package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.BlockBalance;
import br.com.terralix.config.EconomySettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.ShopItem;
import br.com.terralix.permissions.ClaimRole;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Espaço a mais, comprado com o dinheiro do servidor. */
public final class ShopCommands implements CommandGroup {

    /** @param claim {@code null} para o que é do jogador, e não de um terreno */
    private record Purchase(ShopItem item, @Nullable Long claim, EconomySettings.Offer offer) {
    }

    private static final List<String> ITEMS = Arrays.stream(ShopItem.values()).map(ShopItem::id).toList();

    private final Confirmations<Purchase> purchases = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final Context context;
    private final Payments payments;
    private final BlockBalance balances;

    public ShopCommands(CommandSupport support, Context context, Payments payments, BlockBalance balances) {
        this.support = support;
        this.context = context;
        this.payments = payments;
        this.balances = balances;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("loja", Permissions.SHOP, support.player(Payments.MODULE, this::show)),
                action("comprar", Permissions.SHOP, support.usage("/terreno comprar <" + String.join("|", ITEMS) + ">"))
                        .then(action("confirmar", Permissions.SHOP, support.player(Payments.MODULE, this::buy)))
                        .then(choice("item", ITEMS).executes(support.run(Payments.MODULE,
                                (p, c) -> askToBuy(p, getString(c, "item"))))));
    }

    private void show(Player player) {
        support.send(player, "loja.titulo");
        context.settings().get().economy().shop().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .filter(entry -> isSold(entry.getKey(), entry.getValue()))
                .forEach(entry -> support.send(player, "loja.linha",
                        component("item", support.text("loja.item." + entry.getKey().id(),
                                unparsed("quantidade", String.valueOf(entry.getValue().amount())))),
                        unparsed("preco", payments.format(entry.getValue().price())),
                        component("comprar", support.text("loja.botao").clickEvent(
                                ClickEvent.runCommand("/terreno comprar " + entry.getKey().id())))));
    }

    private void askToBuy(Player player, String id) {
        Optional<ShopItem> item = ShopItem.byId(id);
        if (item.isEmpty() || !isSold(item.get(), offer(item.get()))) {
            support.send(player, "loja.inexistente", unparsed("itens", support.words(ITEMS)));
            return;
        }
        EconomySettings.Offer offer = offer(item.get());
        if (item.get().isPersonal()) {
            ask(player, new Purchase(item.get(), null, offer), bought(player.getUniqueId(), item.get()));
        } else {
            support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim ->
                    ask(player, new Purchase(item.get(), claim.id(), offer), item.get().bought(claim.extras())));
        }
    }

    /** Quanto de um item pessoal o jogador já comprou. */
    private int bought(UUID player, ShopItem item) {
        return item == ShopItem.CLAIMS ? context.claims().extraClaims(player) : (int) balances.of(player).bought();
    }

    /** Sem saldo de blocos, não há por que comprar blocos. */
    private boolean isSold(ShopItem item, EconomySettings.Offer offer) {
        return offer.maximum() > 0 && (item != ShopItem.BLOCKS || balances.isActive());
    }

    private EconomySettings.Offer offer(ShopItem item) {
        return context.settings().get().economy().shop().get(item);
    }

    private void ask(Player player, Purchase purchase, int bought) {
        if (hasRoom(player, purchase, bought) && payments.canPay(player, purchase.offer().price())) {
            purchases.ask(player.getUniqueId(), purchase);
            support.ask(player, "loja.confirmar", component("item", name(purchase)),
                    unparsed("preco", payments.format(purchase.offer().price())));
        }
    }

    private Component name(Purchase purchase) {
        return support.text("loja.item." + purchase.item().id(),
                unparsed("quantidade", String.valueOf(purchase.offer().amount())));
    }

    private boolean hasRoom(Player player, Purchase purchase, int bought) {
        boolean room = (long) bought + purchase.offer().amount() <= purchase.offer().maximum();
        if (!room) {
            support.send(player, "loja.maximo", unparsed("maximo", String.valueOf(purchase.offer().maximum())),
                    unparsed("comprado", String.valueOf(bought)));
        }
        return room;
    }

    private void buy(Player player) {
        UUID id = player.getUniqueId();
        // Um reload pode ter mudado o preço depois da pergunta.
        Optional<Purchase> found = purchases.take(id).filter(p -> p.offer().equals(offer(p.item())));
        if (found.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        Purchase purchase = found.get();
        int amount = purchase.offer().amount();
        double price = purchase.offer().price();
        if (purchase.claim() == null) {
            if (hasRoom(player, purchase, bought(id, purchase.item())) && payments.canPay(player, price)) {
                finish(player, purchase, payments.pay(id, price, () -> purchase.item() == ShopItem.CLAIMS
                        ? context.claims().addClaims(id, amount) : balances.buy(id, amount)));
            }
            return;
        }
        context.claims().byId(purchase.claim()).filter(claim -> support.isAtLeast(player, claim, ClaimRole.ADMIN))
                .ifPresentOrElse(claim -> {
                    if (hasRoom(player, purchase, purchase.item().bought(claim.extras())) && payments.canPay(player, price)) {
                        finish(player, purchase, payments.pay(id, price, () ->
                                context.claims().addExtras(claim, purchase.item().extras(amount), id)));
                    }
                }, () -> support.send(player, "nada-a-confirmar"));
    }

    private void finish(Player player, Purchase purchase, CompletableFuture<Void> paid) {
        support.whenDone(player, paid, ignored -> support.send(player, "loja.comprou",
                component("item", name(purchase)), unparsed("preco", payments.format(purchase.offer().price()))));
    }
}
