package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Messages;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** {@code /terreno listar [ordem] [página]}: os terrenos do jogador, com ordem e páginas clicáveis. */
final class ClaimList {

    private enum Order {
        MUNDO, TAMANHO, SUBTERRENOS, NOME;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final int PAGE_SIZE = 8;
    /** Quantos números de página aparecem de cada lado da atual. */
    private static final int NEARBY_PAGES = 4;

    private final ClaimService claims;
    private final Supplier<Messages> messages;

    ClaimList(ClaimService claims, Supplier<Messages> messages) {
        this.claims = claims;
        this.messages = messages;
    }

    /** @param forPlayers adapta uma ação de jogador para qualquer pessoa que use o comando */
    LiteralArgumentBuilder<CommandSourceStack> node(Function<Consumer<Player>, Consumer<CommandSender>> forPlayers) {
        LiteralArgumentBuilder<CommandSourceStack> node =
                action("listar", Permissions.CLAIM_LIST, forPlayers.apply(p -> send(p, Order.MUNDO, 1)));
        for (Order order : Order.values()) {
            node.then(action(order.id(), Permissions.CLAIM_LIST, forPlayers.apply(p -> send(p, order, 1)))
                    .then(argument("pagina", integer(1)).executes(context -> {
                        int page = getInteger(context, "pagina");
                        forPlayers.apply(p -> send(p, order, page)).accept(context.getSource().getSender());
                        return Command.SINGLE_SUCCESS;
                    })));
        }
        return node;
    }

    private void send(Player player, Order order, int requestedPage) {
        Messages texts = messages.get();
        List<Claim> owned = claims.ownedBy(player.getUniqueId()).stream()
                .sorted(comparator(player.getServer(), order))
                .toList();
        if (owned.isEmpty()) {
            texts.send(player, "terreno.listar.vazio");
            return;
        }
        int pages = Math.ceilDiv(owned.size(), PAGE_SIZE);
        int page = Math.min(requestedPage, pages);

        texts.send(player, "terreno.listar.titulo", unparsed("jogador", player.getName()),
                unparsed("quantidade", String.valueOf(owned.size())),
                unparsed("maximo", String.valueOf(claims.maxClaims(player.getUniqueId()))));
        if (claims.hasBalances()) {
            texts.send(player, "terreno.listar.saldo",
                    unparsed("saldo", String.valueOf(claims.balance(player.getUniqueId()))),
                    unparsed("usados", String.valueOf(claims.spentBlocks(player.getUniqueId()))));
        }
        texts.send(player, "terreno.listar.ordem", component("opcoes", orders(texts, order)));
        owned.stream().skip((long) (page - 1) * PAGE_SIZE).limit(PAGE_SIZE).forEach(claim -> {
            ClaimArea area = claim.area();
            texts.send(player, "terreno.listar.linha", unparsed("terreno", claim.name()),
                    unparsed("mundo", worldName(player.getServer(), claim)),
                    unparsed("x", String.valueOf(((long) area.minX() + area.maxX()) / 2)),
                    unparsed("z", String.valueOf(((long) area.minZ() + area.maxZ()) / 2)),
                    unparsed("blocos", String.valueOf(area.blocks())),
                    unparsed("largura", String.valueOf(area.width())),
                    unparsed("comprimento", String.valueOf(area.length())),
                    unparsed("subterrenos", String.valueOf(claim.subdivisions().size())),
                    unparsed("membros", String.valueOf(claim.members().size())));
        });
        if (pages > 1) {
            texts.send(player, "terreno.listar.paginas", unparsed("pagina", String.valueOf(page)),
                    unparsed("paginas", String.valueOf(pages)),
                    component("anterior", arrow(texts, "anterior", order, page - 1, pages)),
                    component("proxima", arrow(texts, "proxima", order, page + 1, pages)),
                    component("numeros", numbers(texts, order, page, pages)));
        }
    }

    private static Comparator<Claim> comparator(Server server, Order order) {
        Comparator<Claim> byName = Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER);
        return switch (order) {
            case MUNDO -> Comparator.<Claim, String>comparing(claim -> worldName(server, claim)).thenComparing(byName);
            case TAMANHO -> Comparator.<Claim>comparingLong(claim -> claim.area().blocks()).reversed()
                    .thenComparing(byName);
            case SUBTERRENOS -> Comparator.<Claim>comparingInt(claim -> claim.subdivisions().size()).reversed()
                    .thenComparing(byName);
            case NOME -> byName;
        };
    }

    private static String worldName(Server server, Claim claim) {
        World world = server.getWorld(claim.area().world());
        return world == null ? "?" : world.getName();
    }

    private static Component orders(Messages texts, Order current) {
        List<Component> options = List.of(Order.values()).stream()
                .map(order -> option(texts, "ordem", order == current, texts.get("terreno.listar.por." + order.id()), order, 1))
                .toList();
        return Component.join(JoinConfiguration.separator(Component.text("/")), options);
    }

    private static Component numbers(Messages texts, Order order, int current, int pages) {
        List<Component> numbers = IntStream
                .rangeClosed(Math.max(1, current - NEARBY_PAGES), Math.min(pages, current + NEARBY_PAGES))
                .mapToObj(page -> option(texts, "pagina", page == current, Component.text(page), order, page))
                .toList();
        return Component.join(JoinConfiguration.separator(Component.space()), numbers);
    }

    private static Component arrow(Messages texts, String key, Order order, int page, int pages) {
        return page < 1 || page > pages ? Component.empty() : link(texts.get("terreno.listar." + key), order, page);
    }

    /** Uma opção da lista: destacada se for a atual; se não, um link para ela. */
    private static Component option(Messages texts, String kind, boolean current, Component label, Order order, int page) {
        TagResolver value = component("opcao", label);
        return current
                ? texts.get("terreno.listar." + kind + "-atual", value)
                : link(texts.get("terreno.listar." + kind + "-outra", value), order, page);
    }

    private static Component link(Component text, Order order, int page) {
        return text.clickEvent(ClickEvent.runCommand("/terreno listar " + order.id() + " " + page));
    }
}
