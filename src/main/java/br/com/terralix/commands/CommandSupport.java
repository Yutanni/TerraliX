package br.com.terralix.commands;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.Perk;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.ConsoleText;
import br.com.terralix.config.Language;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.rental.RentalStatus;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** O que os comandos de terreno têm em comum: respostas, argumentos e as verificações de acesso. */
public final class CommandSupport {

    static final int PAGE_SIZE = 8;
    public static final String YES = "sim";
    public static final String NO = "nao";

    /** O terreno ou subterreno de que trata o comando pedido por um menu, mesmo longe dele. */
    public record Focus(long claim, @Nullable Long subdivision) {
    }

    private final Context context;
    private final ConsoleText console;
    private final ClaimService claims;
    private final ClaimAccess access;
    private final PlayerNames names;
    private final RentalService rentals;

    private @Nullable Focus focus;
    private boolean answered;
    private boolean asked;

    public CommandSupport(Context context, RentalService rentals, ConsoleText console) {
        this.context = context;
        this.console = console;
        this.claims = context.claims();
        this.access = context.access();
        this.names = context.names();
        this.rentals = rentals;
    }

    /** Os detalhes de um registro no idioma do servidor. No banco eles ficam sempre em português. */
    Component details(String recorded) {
        return Component.text(console.translate(recorded));
    }

    /** Executa um comando como se o jogador estivesse no lugar de {@code place}. */
    public void runAt(Player player, @Nullable Focus place, String command) {
        focus = place;
        try {
            player.performCommand(messages().command(command));
        } finally {
            focus = null;
        }
    }

    /**
     * Executa um comando que pede confirmação e já responde a ela, porque a pessoa confirmou em um
     * menu. Se o comando recusar o pedido, a confirmação não é enviada.
     */
    public void runConfirmed(Player player, @Nullable Focus place, String command, String confirmation) {
        answered = true;
        asked = false;
        try {
            runAt(player, place, command);
        } finally {
            answered = false;
        }
        if (asked) {
            runAt(player, place, confirmation);
        }
    }

    // Respostas

    /** Pede uma confirmação, a não ser que a pessoa já tenha confirmado em um menu. */
    void ask(Player player, String key, TagResolver... placeholders) {
        asked = true;
        if (!answered) {
            send(player, key, placeholders);
        }
    }

    /** Se a pessoa já confirmou em um menu, e não precisa ler de novo o que está aceitando. */
    boolean hasAnswered() {
        return answered;
    }

    void send(CommandSender sender, String key, TagResolver... placeholders) {
        messages().send(sender, key, placeholders);
    }

    Messages messages() {
        return context.messages().get();
    }

    /** Uma palavra dos comandos, como o nome de uma cor, no idioma do servidor. */
    public String commandWord(String original) {
        return messages().word(original);
    }

    /** As opções de um argumento, para uma mensagem. */
    String words(Collection<String> originals) {
        return originals.stream().map(this::commandWord).collect(Collectors.joining(", "));
    }

    Component text(String key, TagResolver... placeholders) {
        return context.messages().get().get(key, placeholders);
    }

    boolean hasText(String key) {
        return context.messages().get().has(key);
    }

    String name(UUID player) {
        return names.of(player);
    }

    Component roleName(ClaimRole role) {
        return text("cargo." + role.id());
    }

    /** Todas as permissões, com cores diferentes para as que valem e as que não valem. */
    public Component actions(Predicate<ClaimAction> allowed) {
        return Component.join(JoinConfiguration.separator(Component.space()), Arrays.stream(ClaimAction.values())
                .map(action -> text(allowed.test(action) ? "permissao.permitida" : "permissao.negada",
                        unparsed("permissao", commandWord(action.id()))))
                .toList());
    }

    /** Avisa o jogador se a gravação falhar; se não, segue com {@code success}. */
    <T> void whenDone(Player player, CompletableFuture<T> work, Consumer<T> success) {
        // Um erro ao responder também precisa chegar ao console.
        context.logFailure(work.handle((result, error) -> {
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            if (cause == null) {
                success.accept(result);
            } else if (cause instanceof ClaimService.BusyException) {
                send(player, "terreno.salvando");
            } else if (cause instanceof Payments.RefusedException) {
                send(player, "dinheiro.recusado");
            } else {
                context.logger().log(Level.SEVERE, "Falha ao gravar uma alteração de " + player.getName() + ".", error);
                send(player, "erro-ao-gravar");
            }
            return null;
        }), "Falha ao responder a " + player.getName() + ".");
    }

    /** Os links para a página anterior e a próxima, se houver mais de uma. */
    void sendPages(CommandSender sender, int page, int pages, IntFunction<String> command) {
        if (pages > 1) {
            send(sender, "paginas.linha", unparsed("pagina", String.valueOf(page)), unparsed("paginas", String.valueOf(pages)),
                    component("anterior", page == 1 ? Component.empty() : pageLink("anterior", command.apply(page - 1))),
                    component("proxima", page == pages ? Component.empty() : pageLink("proxima", command.apply(page + 1))));
        }
    }

    private Component pageLink(String key, String command) {
        return text("paginas." + key).clickEvent(ClickEvent.runCommand(command));
    }

    /**
     * Mostra uma página de uma lista.
     *
     * @param title   recebe {@code <quantidade>}
     * @param command o comando que abre uma página, pelo número dela
     */
    <T> void sendList(CommandSender sender, List<T> all, int requestedPage, String title, IntFunction<String> command,
                      Consumer<T> line, TagResolver... placeholders) {
        int pages = Math.max(1, Math.ceilDiv(all.size(), PAGE_SIZE));
        int page = Math.clamp(requestedPage, 1, pages);
        send(sender, title, TagResolver.resolver(TagResolver.resolver(placeholders),
                unparsed("quantidade", String.valueOf(all.size()))));
        all.stream().skip((long) (page - 1) * PAGE_SIZE).limit(PAGE_SIZE).forEach(line);
        sendPages(sender, page, pages, command);
    }

    /** Um número com separador de milhares, como "12.500". */
    public static String number(long value) {
        return Language.current().number(value);
    }

    /** Uma nota de 1 a 5, como "4,5". */
    public static String stars(double average) {
        return Language.current().decimal(average);
    }

    public static String date(Instant when) {
        return Language.current().date(when);
    }

    /** Onde fica o centro de um terreno, como "world (10, -20)". */
    public String where(Claim claim) {
        World world = context.server().getWorld(claim.area().world());
        return (world == null ? "?" : world.getName()) + " (" + ((long) claim.area().minX() + claim.area().maxX()) / 2 + ", "
                + ((long) claim.area().minZ() + claim.area().maxZ()) / 2 + ")";
    }

    // Peças da árvore de comandos

    /** Só segue se quem digitou for um jogador e o módulo de terrenos estiver ligado. */
    Consumer<CommandSender> player(Consumer<Player> handler) {
        return sender -> {
            if (!(sender instanceof Player player)) {
                send(sender, "so-jogadores");
            } else if (!claims.isActive()) {
                send(sender, "terreno.desativado");
            } else {
                handler.accept(player);
            }
        };
    }

    /** Como {@link #player(Consumer)}, para quem precisa dos argumentos. */
    Command<CommandSourceStack> run(BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return context -> {
            player(p -> handler.accept(p, context)).accept(context.getSource().getSender());
            return Command.SINGLE_SUCCESS;
        };
    }

    /** Só segue se quem digitou for um jogador e o módulo estiver ligado. */
    Consumer<CommandSender> player(String module, Consumer<Player> handler) {
        return sender -> {
            if (!(sender instanceof Player player)) {
                send(sender, "so-jogadores");
            } else if (!context.isActive(module)) {
                send(sender, "modulo-desativado");
            } else {
                handler.accept(player);
            }
        };
    }

    Command<CommandSourceStack> run(String module, BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return context -> {
            player(module, p -> handler.accept(p, context)).accept(context.getSource().getSender());
            return Command.SINGLE_SUCCESS;
        };
    }

    Consumer<CommandSender> usage(String usage) {
        return sender -> sendUsage(sender, usage);
    }

    /** @param usage o comando em português, com os argumentos entre {@code <>} ou {@code []} */
    void sendUsage(CommandSender sender, String usage) {
        send(sender, "uso", unparsed("comando", messages().command(usage)));
    }

    /** Se a pessoa escreveu "limpar" no lugar de um texto, no idioma dela. */
    static boolean isClear(String text) {
        return text.equalsIgnoreCase("limpar") || text.equalsIgnoreCase("clear");
    }

    /** Um texto livre, que vai até o fim do comando. */
    RequiredArgumentBuilder<CommandSourceStack, String> freeText(String name, BiConsumer<Player, String> handler) {
        return argument(name, greedyString())
                .executes(run((player, context) -> handler.accept(player, getString(context, name).strip())));
    }

    /** O nome de um jogador, sugerindo quem está no servidor. */
    RequiredArgumentBuilder<CommandSourceStack, String> playerName() {
        return argument("jogador", word()).suggests((context, builder) -> {
            CommandSender sender = context.getSource().getSender();
            for (Player online : sender.getServer().getOnlinePlayers()) {
                boolean visible = !(sender instanceof Player viewer) || viewer.canSee(online);
                if (visible && startsWith(online.getName(), builder.getRemaining())) {
                    builder.suggest(online.getName());
                }
            }
            return builder.buildFuture();
        });
    }

    /** Uma palavra entre {@code options}. Quem lê o valor ainda precisa verificar se ele existe. */
    static RequiredArgumentBuilder<CommandSourceStack, String> choice(String name, Collection<String> options) {
        return argument(name, word()).suggests((context, builder) -> {
            options.stream().filter(option -> startsWith(option, builder.getRemaining())).forEach(builder::suggest);
            return builder.buildFuture();
        });
    }

    static boolean startsWith(String text, String start) {
        return text.toLowerCase(Locale.ROOT).startsWith(start.toLowerCase(Locale.ROOT));
    }

    // Verificações. Quando devolvem vazio, o jogador já foi avisado do motivo.

    Optional<Claim> claimHere(Player player) {
        Optional<Claim> claim = focus == null
                ? Optional.ofNullable(claims.at(player.getLocation())) : claims.byId(focus.claim());
        if (claim.isEmpty()) {
            send(player, "terreno.fora");
        }
        return claim;
    }

    /** O terreno em que o jogador está, se ele tiver ao menos o cargo {@code role}. */
    Optional<Claim> claimHere(Player player, ClaimRole role) {
        return claimHere(player).filter(claim -> {
            boolean allowed = isAtLeast(player, claim, role);
            if (!allowed) {
                send(player, claim.roleOf(player.getUniqueId()) == ClaimRole.VISITOR
                        ? "terreno.nao-e-seu" : "terreno.cargo-insuficiente");
            }
            return allowed;
        });
    }

    /** Se o jogador tem ao menos o cargo, sem avisar nada. */
    boolean isAtLeast(Player player, Claim claim, ClaimRole role) {
        return access.isAtLeast(player, claim, role);
    }

    Optional<Subdivision> subdivisionHere(Player player, Claim claim) {
        Location at = player.getLocation();
        Optional<Subdivision> subdivision = focus == null
                ? Optional.ofNullable(claim.equals(claims.at(at))
                        ? claim.subdivisionAt(at.getBlockX(), at.getBlockY(), at.getBlockZ()) : null)
                : Optional.ofNullable(focus.subdivision()).flatMap(claim::subdivision);
        if (subdivision.isEmpty()) {
            send(player, "sub.fora");
        }
        return subdivision;
    }

    /** Se o nível do terreno já liberou um recurso. */
    boolean hasPerk(Player player, Claim claim, Perk perk) {
        Settings settings = context.settings().get();
        Optional<Settings.Level> required = settings.levels().stream().filter(l -> l.perks().contains(perk)).findFirst();
        if (required.isEmpty() || settings.level(claim.level()).perks().contains(perk)) {
            return true;
        }
        send(player, "terreno.nivel.recurso", unparsed("nivel", required.get().name()));
        return false;
    }

    /** O que acontece com o contrato a seguir, e quando. */
    public Component situation(Rental rental, Payments payments) {
        Duration left = switch (rental.status()) {
            case CLOSING -> rentals.withdrawalLeft(rental);
            case PAYMENT_DUE, DEFAULTED -> rental.state().clock();
            default -> Duration.between(Instant.now(), rental.paidUntil());
        };
        return text("aluguel.situacao." + (rental.status() == RentalStatus.ACTIVE && rental.endsNext()
                        ? "acabando" : rental.status().id()), unparsed("tempo", Durations.text(left)),
                unparsed("preco", payments.format(rental.due())));
    }

    /** Um terreno com inquilinos, em leilão ou ainda sendo pago não pode sumir. */
    boolean isUnbound(Player player, Claim claim) {
        if (claims.isPledged(claim)) {
            send(player, "terreno.comprometido");
            return false;
        }
        boolean rented = rentals.hasRentals(claim);
        if (rented) {
            send(player, "aluguel.terreno-alugado");
        }
        return !rented;
    }

    boolean isVacant(Player player, Subdivision subdivision) {
        boolean rented = rentals.rental(subdivision).isPresent();
        if (rented) {
            send(player, "aluguel.ocupado", unparsed("subterreno", subdivision.name()));
        }
        return !rented;
    }

    /** Quem aluga um lugar do terreno só perde o acesso com o fim do contrato. */
    boolean isNotTenant(Player player, Claim claim, UUID target) {
        boolean tenant = rentals.of(target).stream().anyMatch(rental -> rental.claim() == claim.id());
        if (tenant) {
            send(player, "aluguel.tem-contrato", unparsed("jogador", names.of(target)));
        }
        return !tenant;
    }

    /** @param candidates jogadores ligados ao terreno, procurados antes dos outros */
    Optional<UUID> target(Player player, String name, Collection<UUID> candidates) {
        Optional<UUID> found = names.find(name, candidates);
        if (found.isEmpty()) {
            send(player, "jogador-desconhecido", unparsed("jogador", name));
        }
        return found;
    }
}
