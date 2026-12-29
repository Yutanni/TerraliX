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
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.RentalSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.economy.rental.RentalService.Ending;
import br.com.terralix.economy.rental.RentalStatus;
import br.com.terralix.economy.rental.RentalTerms;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.utils.Durations;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** {@code /terreno aluguel}: quase tudo vale para o subterreno em que o jogador está. */
public final class RentalCommands implements CommandGroup {

    private sealed interface Request {

        record Rent(long claim, long subdivision, RentalTerms terms) implements Request {
        }

        record Cancel(long claim, long subdivision, long rental) implements Request {
        }

        record Finish(long claim, long subdivision, long rental) implements Request {
        }
    }

    /** O que o dono digita para pôr um preço. */
    private record Price(double price, String period, String payments, double deposit) {
    }

    @FunctionalInterface
    private interface PriceHandler {

        void handle(Player player, CommandContext<CommandSourceStack> arguments, Price price);
    }

    private static final double MAX_TYPED_PRICE = 1e12;
    private static final int HISTORY_SIZE = 10;
    private static final String FOREVER = "sempre";
    private static final String ALL = "tudo";
    private static final Map<String, Duration> PERIODS = Map.of("diario", Duration.ofDays(1), "semanal", Duration.ofDays(7),
            "quinzenal", Duration.ofDays(15), "mensal", Duration.ofDays(30));

    private final Confirmations<Request> requests = new Confirmations<>(Duration.ofSeconds(60));
    private final CommandSupport support;
    private final Context context;
    private final RentalService rentals;
    private final Payments payments;

    public RentalCommands(CommandSupport support, Context context, RentalService rentals, Payments payments) {
        this.support = support;
        this.context = context;
        this.rentals = rentals;
        this.payments = payments;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(node("aluguel", this::own)
                .then(node("listar", p -> listAvailable(p, 1))
                        .then(argument("pagina", integer(1)).executes(run((p, c) -> listAvailable(p, getInteger(c, "pagina"))))))
                .then(node("contrato", this::contract))
                // O dono
                .then(usage("oferecer", "<preço> <prazo> [cobranças] [caução]").then(price((p, c, price) -> offer(p, price))))
                .then(usage("propor", "<jogador> <preço> <prazo> [cobranças] [caução]").then(support.playerName()
                        .then(price((p, c, price) -> propose(p, getString(c, "jogador"), price)))))
                .then(node("retirar", this::withdraw))
                .then(usage("permissao", "<ação|tudo> <sim|nao>").then(choice("acao", actionNames())
                        .then(yesOrNo((p, c, yes) -> setAction(p, getString(c, "acao"), yes)))))
                .then(usage("dividir", "<sim|nao>").then(yesOrNo((p, c, yes) -> setSharing(p, yes))))
                .then(usage("regras", "<texto|limpar>").then(argument("texto", greedyString())
                        .executes(run((p, c) -> setRules(p, getString(c, "texto").strip())))))
                // Quem aluga
                .then(node("alugar", this::askToRent).then(node("confirmar", this::rent)))
                .then(proposal("aceitar", this::askToAccept))
                .then(proposal("recusar", this::refuseProposal))
                .then(node("pagar", this::pay))
                .then(node("renovar", this::pay))
                .then(usage("automatico", "<sim|nao>").then(yesOrNo((p, c, yes) -> setAutomatic(p, yes))))
                .then(usage("autorizar", "<jogador> [tempo]").then(support.playerName()
                        .executes(run((p, c) -> authorize(p, getString(c, "jogador"), null)))
                        .then(choice("tempo", List.of("2h", "1d", "7d")).executes(run((p, c) ->
                                authorize(p, getString(c, "jogador"), getString(c, "tempo")))))))
                .then(usage("desautorizar", "<jogador>").then(support.playerName()
                        .executes(run((p, c) -> revoke(p, getString(c, "jogador"))))))
                .then(node("entregar", this::askToFinish).then(node("confirmar", this::finish)))
                .then(node("buscar", this::collect))
                // Os dois
                .then(node("cancelar", this::askToCancel).then(node("confirmar", this::cancel)))
                .then(node("pagamentos", this::history)));
    }

    // Peças da árvore

    private LiteralArgumentBuilder<CommandSourceStack> node(String name, Consumer<Player> handler) {
        return action(name, Permissions.RENTAL, support.player(RentalService.MODULE, handler));
    }

    private LiteralArgumentBuilder<CommandSourceStack> usage(String name, String arguments) {
        return action(name, Permissions.RENTAL, support.usage("/terreno aluguel " + name + " " + arguments));
    }

    private Command<CommandSourceStack> run(BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return support.run(RentalService.MODULE, handler);
    }

    private ArgumentBuilder<CommandSourceStack, ?> price(PriceHandler handler) {
        return argument("preco", doubleArg(0, MAX_TYPED_PRICE)).then(choice("prazo", List.of("diario", "semanal",
                "quinzenal", "mensal", "12h"))
                .executes(run((p, c) -> handler.handle(p, c, new Price(getDouble(c, "preco"), getString(c, "prazo"), "", 0))))
                .then(choice("cobrancas", List.of(FOREVER, "1", "4", "12"))
                        .executes(run((p, c) -> handler.handle(p, c, new Price(getDouble(c, "preco"), getString(c, "prazo"),
                                getString(c, "cobrancas"), 0))))
                        .then(argument("caucao", doubleArg(0, MAX_TYPED_PRICE)).executes(run((p, c) -> handler.handle(p, c,
                                new Price(getDouble(c, "preco"), getString(c, "prazo"), getString(c, "cobrancas"),
                                        getDouble(c, "caucao"))))))));
    }

    @FunctionalInterface
    private interface AnswerHandler {

        void handle(Player player, CommandContext<CommandSourceStack> arguments, boolean yes);
    }

    private ArgumentBuilder<CommandSourceStack, ?> yesOrNo(AnswerHandler handler) {
        return choice("valor", List.of(CommandSupport.YES, CommandSupport.NO)).executes(run((player, c) -> {
            String value = getString(c, "valor");
            if (value.equals(CommandSupport.YES) || value.equals(CommandSupport.NO)) {
                handler.handle(player, c, value.equals(CommandSupport.YES));
            } else {
                support.send(player, "aluguel.sim-ou-nao");
            }
        }));
    }

    private LiteralArgumentBuilder<CommandSourceStack> proposal(String name, BiConsumer<Player, Rental> handler) {
        return node(name, player -> proposalFor(player, null, handler)).then(argument("numero", longArg(1))
                .executes(run((p, c) -> proposalFor(p, getLong(c, "numero"), handler))));
    }

    private static List<String> actionNames() {
        return Stream.concat(Stream.of(ALL), Arrays.stream(ClaimAction.values()).map(ClaimAction::id)).toList();
    }

    // Consultas

    private void own(Player player) {
        UUID id = player.getUniqueId();
        List<Rental> own = rentals.of(id);
        support.send(player, own.isEmpty() ? "aluguel.meus.vazio" : "aluguel.meus.titulo");
        for (Rental rental : own) {
            context.claims().byId(rental.claim()).ifPresent(claim -> support.send(player, "aluguel.meus.linha",
                    unparsed("lugar", RentalService.describe(claim, rental)),
                    unparsed("preco", payments.format(rental.price())),
                    unparsed("prazo", Durations.text(rental.terms().period())),
                    component("situacao", support.situation(rental, payments)), unparsed("id", String.valueOf(claim.id()))));
        }
        for (Rental proposal : rentals.proposalsFor(id)) {
            context.claims().byId(proposal.claim()).ifPresent(claim -> support.send(player, "aluguel.meus.proposta",
                    unparsed("lugar", RentalService.describe(claim, proposal)), unparsed("jogador", support.name(claim.owner())),
                    unparsed("preco", payments.format(proposal.price())),
                    unparsed("prazo", Durations.text(proposal.terms().period())),
                    unparsed("tempo", Durations.text(Duration.between(Instant.now(), rentals.expiresAt(proposal)))),
                    unparsed("id", String.valueOf(proposal.id()))));
        }
        int stored = rentals.storage().count(id);
        if (stored > 0) {
            support.send(player, "aluguel.meus.guardados", unparsed("quantidade", String.valueOf(stored)));
        }
    }

    private void listAvailable(Player player, int page) {
        support.sendList(player, List.copyOf(rentals.available().entrySet()), page, "aluguel.livres.titulo",
                target -> "/terreno aluguel listar " + target, entry -> {
                    RentalTerms offer = rentals.offer(entry.getKey()).orElseThrow();
                    support.send(player, "aluguel.livres.linha",
                            unparsed("lugar", entry.getValue().name() + "/" + entry.getKey().name()),
                            unparsed("dono", support.name(entry.getValue().owner())),
                            unparsed("preco", payments.format(offer.price())),
                            unparsed("prazo", Durations.text(offer.period())),
                            unparsed("onde", support.where(entry.getValue())),
                            unparsed("id", String.valueOf(entry.getValue().id())));
                });
    }

    /** O contrato do lugar ou, se ele estiver livre, as condições de quem pode alugar. */
    private void contract(Player player) {
        support.claimHere(player).ifPresent(claim -> support.subdivisionHere(player, claim).ifPresent(subdivision -> {
            boolean owner = support.isAtLeast(player, claim, ClaimRole.OWNER);
            Optional<Rental> rental = rentals.rental(subdivision);
            if (rental.isPresent()) {
                if (owner || rental.get().tenant().equals(player.getUniqueId())) {
                    showTerms(player, claim, subdivision, rental.get().terms());
                    showProgress(player, rental.get());
                } else {
                    support.send(player, "aluguel.nao-e-seu");
                }
                return;
            }
            Optional<RentalTerms> terms = owner ? Optional.of(rentals.terms(subdivision))
                    : rentals.termsFor(player.getUniqueId(), subdivision);
            terms.ifPresentOrElse(t -> showTerms(player, claim, subdivision, t),
                    () -> support.send(player, "aluguel.problema.sem-oferta"));
        }));
    }

    private void showTerms(Player player, Claim claim, Subdivision subdivision, RentalTerms terms) {
        support.send(player, "aluguel.contrato.titulo", unparsed("lugar", claim.name() + "/" + subdivision.name()),
                unparsed("dono", support.name(claim.owner())));
        support.send(player, "aluguel.contrato.preco", unparsed("preco", payments.format(terms.price())),
                unparsed("prazo", Durations.text(terms.period())));
        support.send(player, terms.isOpenEnded() ? "aluguel.contrato.indeterminado" : "aluguel.contrato.duracao",
                unparsed("quantidade", String.valueOf(terms.payments())),
                unparsed("tempo", Durations.text(terms.period().multipliedBy(Math.max(1, terms.payments())))));
        if (terms.deposit() > 0) {
            support.send(player, "aluguel.contrato.caucao", unparsed("preco", payments.format(terms.deposit())));
        }
        support.send(player, "aluguel.contrato.permissoes", component("permissoes", support.actions(terms.actions()::contains)));
        support.send(player, terms.sharing() ? "aluguel.contrato.divide" : "aluguel.contrato.nao-divide");
        if (!terms.rules().isEmpty()) {
            support.send(player, "aluguel.contrato.regras", unparsed("texto", terms.rules()));
        }
    }

    private void showProgress(Player player, Rental rental) {
        support.send(player, "aluguel.contrato.inquilino", unparsed("jogador", support.name(rental.tenant())),
                unparsed("data", CommandSupport.date(rental.createdAt())));
        support.send(player, "aluguel.contrato.situacao", component("situacao", support.situation(rental, payments)));
        if (!rental.guests().isEmpty()) {
            support.send(player, "aluguel.contrato.convidados", unparsed("jogadores", rental.guests().entrySet().stream()
                    .map(guest -> support.name(guest.getKey()) + (guest.getValue().equals(Rental.FOREVER) ? ""
                            : " (" + Durations.text(Duration.between(Instant.now(), guest.getValue())) + ")"))
                    .sorted().collect(Collectors.joining(", "))));
        }
    }

    private void history(Player player) {
        UUID id = player.getUniqueId();
        support.whenDone(player, rentals.payments(id, HISTORY_SIZE), found -> {
            support.send(player, found.isEmpty() ? "aluguel.pagamentos.vazio" : "aluguel.pagamentos.titulo");
            found.forEach(payment -> support.send(player, "aluguel.pagamentos." + switch (payment.kind()) {
                        case DEPOSIT -> "caucao";
                        case DEPOSIT_RETURN -> "caucao-devolvida";
                        default -> payment.payer().equals(id) ? "pagou" : "recebeu";
                    }, unparsed("data", CommandSupport.date(payment.paidAt())), unparsed("lugar", payment.place()),
                    unparsed("preco", payments.format(payment.amount())),
                    component("motivo", support.text("aluguel.pagamentos.motivo." + switch (payment.kind()) {
                        case RENT -> "contrato";
                        case RENEWAL -> "cobranca";
                        case REFUND -> "devolucao";
                        case FINE -> "multa";
                        case DEPOSIT, DEPOSIT_RETURN, DEPOSIT_KEPT -> "caucao";
                    })),
                    unparsed("jogador", support.name(payment.payer().equals(id) ? payment.receiver() : payment.payer()))));
        });
    }

    // O dono

    private void offer(Player player, Price typed) {
        subdivisionOfOwner(player, (claim, subdivision) -> terms(player, subdivision, typed).ifPresent(terms ->
                support.whenDone(player, rentals.offer(claim, subdivision, terms, player.getUniqueId()), ignored -> {
                    support.send(player, "aluguel.oferecido", unparsed("subterreno", subdivision.name()),
                            unparsed("preco", payments.format(terms.price())), unparsed("prazo", Durations.text(terms.period())));
                    remindOfContract(player, subdivision);
                })));
    }

    private void propose(Player player, String name, Price typed) {
        subdivisionOfOwner(player, (claim, subdivision) -> support.target(player, name, claim.members().keySet())
                .ifPresent(target -> {
                    Optional<RentalService.Problem> problem = rentals.checkPropose(target, claim, subdivision);
                    if (problem.isPresent()) {
                        refuse(player, problem.get());
                        return;
                    }
                    terms(player, subdivision, typed).ifPresent(terms -> support.whenDone(player,
                            rentals.propose(claim, subdivision, target, terms, player.getUniqueId()), proposal ->
                                    support.send(player, "aluguel.proposto", unparsed("jogador", support.name(target)),
                                            unparsed("subterreno", subdivision.name()), unparsed("tempo", Durations.text(
                                                    Duration.between(Instant.now(), rentals.expiresAt(proposal)))))));
                }));
    }

    /** Junta o que foi digitado às permissões e regras que o dono já escolheu para o lugar. */
    private Optional<RentalTerms> terms(Player player, Subdivision subdivision, Price typed) {
        RentalSettings limits = limits();
        Duration period = Optional.ofNullable(PERIODS.get(typed.period().toLowerCase(Locale.ROOT)))
                .or(() -> Durations.parse(typed.period())).orElse(Duration.ZERO);
        if (period.compareTo(limits.minPeriod()) < 0 || period.compareTo(limits.maxPeriod()) > 0) {
            support.send(player, "aluguel.prazo-invalido", unparsed("minimo", Durations.text(limits.minPeriod())),
                    unparsed("maximo", Durations.text(limits.maxPeriod())));
            return Optional.empty();
        }
        if (typed.price() > limits.maxPrice()) {
            support.send(player, "aluguel.preco-invalido", unparsed("maximo", payments.format(limits.maxPrice())));
            return Optional.empty();
        }
        OptionalInt count = payments(typed.payments(), limits);
        if (count.isEmpty()) {
            support.send(player, limits.openEnded() ? "aluguel.cobrancas-invalidas" : "aluguel.cobrancas-sem-indeterminado",
                    unparsed("maximo", String.valueOf(limits.maxPayments())));
            return Optional.empty();
        }
        // Centavos inteiros, para o que aparece ser igual ao que é cobrado.
        double price = cents(typed.price());
        double deposit = cents(typed.deposit());
        if (deposit > price * limits.maxDeposit()) {
            support.send(player, "aluguel.caucao-invalida", unparsed("maximo", payments.format(price * limits.maxDeposit())));
            return Optional.empty();
        }
        return Optional.of(rentals.terms(subdivision).withPayment(price, period, count.getAsInt(), deposit));
    }

    private static OptionalInt payments(String typed, RentalSettings limits) {
        if (typed.isEmpty()) {
            return OptionalInt.of(limits.openEnded() ? RentalTerms.OPEN_ENDED : 1);
        }
        if (typed.equalsIgnoreCase(FOREVER)) {
            return limits.openEnded() ? OptionalInt.of(RentalTerms.OPEN_ENDED) : OptionalInt.empty();
        }
        if (!typed.matches("\\d{1,4}")) {
            return OptionalInt.empty();
        }
        int count = Integer.parseInt(typed);
        return count >= 1 && count <= limits.maxPayments() ? OptionalInt.of(count) : OptionalInt.empty();
    }

    private static double cents(double amount) {
        return Math.round(amount * 100) / 100.0;
    }

    private void withdraw(Player player) {
        subdivisionOfOwner(player, (claim, subdivision) -> {
            if (rentals.offer(subdivision).isEmpty() && rentals.proposal(subdivision).isEmpty()
                    && rentals.rental(subdivision).isEmpty()) {
                support.send(player, "aluguel.problema.sem-oferta");
                return;
            }
            support.whenDone(player, rentals.withdraw(claim, subdivision, player.getUniqueId()), ignored ->
                    support.send(player, "aluguel.retirado", unparsed("subterreno", subdivision.name())));
        });
    }

    private void setAction(Player player, String name, boolean allowed) {
        List<ClaimAction> actions = name.equalsIgnoreCase(ALL) ? List.of(ClaimAction.values())
                : ClaimAction.byId(name).map(List::of).orElse(List.of());
        if (actions.isEmpty()) {
            support.send(player, "aluguel.permissao-invalida", unparsed("permissoes", support.words(actionNames())));
            return;
        }
        subdivisionOfOwner(player, (claim, subdivision) -> {
            Optional<Rental> rental = rentals.rental(subdivision);
            if (rental.isEmpty()) {
                changeTerms(player, claim, subdivision, terms -> terms.withActions(actions, allowed));
            } else if (rental.get().status() == RentalStatus.CLOSING) {
                refuse(player, RentalService.Problem.CLOSING);
            } else if (!allowed) {
                support.send(player, "aluguel.so-aumenta");
            } else {
                support.whenDone(player, rentals.grant(claim, rental.get(), actions), ignored ->
                        support.send(player, "aluguel.permissao-dada", unparsed("jogador", support.name(rental.get().tenant()))));
            }
        });
    }

    private void setSharing(Player player, boolean sharing) {
        subdivisionOfOwner(player, (claim, subdivision) ->
                changeTerms(player, claim, subdivision, terms -> terms.withSharing(sharing)));
    }

    private void setRules(Player player, String text) {
        if (text.length() > RentalService.MAX_RULES_LENGTH) {
            support.send(player, "aluguel.regras-longas", unparsed("maximo", String.valueOf(RentalService.MAX_RULES_LENGTH)));
            return;
        }
        subdivisionOfOwner(player, (claim, subdivision) -> changeTerms(player, claim, subdivision,
                terms -> terms.withRules(CommandSupport.isClear(text) ? "" : text)));
    }

    private void changeTerms(Player player, Claim claim, Subdivision subdivision, UnaryOperator<RentalTerms> change) {
        RentalTerms terms = change.apply(rentals.terms(subdivision));
        support.whenDone(player, rentals.setTerms(claim, subdivision, terms, player.getUniqueId()), ignored -> {
            support.send(player, "aluguel.condicoes", unparsed("subterreno", subdivision.name()));
            remindOfContract(player, subdivision);
        });
    }

    private void remindOfContract(Player player, Subdivision subdivision) {
        if (rentals.rental(subdivision).isPresent()) {
            support.send(player, "aluguel.vale-depois");
        }
    }

    private void subdivisionOfOwner(Player player, BiConsumer<Claim, Subdivision> handler) {
        support.claimHere(player, ClaimRole.OWNER).ifPresent(claim ->
                support.subdivisionHere(player, claim).ifPresent(subdivision -> handler.accept(claim, subdivision)));
    }

    // Quem aluga

    private void askToRent(Player player) {
        support.claimHere(player).ifPresent(claim -> support.subdivisionHere(player, claim)
                .ifPresent(subdivision -> askToRent(player, claim, subdivision)));
    }

    private void askToAccept(Player player, Rental proposal) {
        context.claims().byId(proposal.claim()).ifPresent(claim -> claim.subdivision(proposal.subdivision())
                .ifPresent(subdivision -> askToRent(player, claim, subdivision)));
    }

    private void askToRent(Player player, Claim claim, Subdivision subdivision) {
        if (!mayRent(player, claim, subdivision)) {
            return;
        }
        RentalTerms terms = rentals.termsFor(player.getUniqueId(), subdivision).orElseThrow();
        requests.ask(player.getUniqueId(), new Request.Rent(claim.id(), subdivision.id(), terms));
        if (!support.hasAnswered()) {
            showTerms(player, claim, subdivision, terms);
        }
        support.ask(player, "aluguel.confirmar", unparsed("lugar", claim.name() + "/" + subdivision.name()),
                unparsed("preco", payments.format(terms.upfront())), unparsed("prazo", Durations.text(terms.period())));
    }

    private boolean mayRent(Player player, Claim claim, Subdivision subdivision) {
        if (context.access().isBarred(player, claim)) {
            support.send(player, "teleporte.recusado.bloqueado", unparsed("terreno", claim.name()));
            return false;
        }
        UUID id = player.getUniqueId();
        Optional<RentalService.Problem> problem = rentals.checkRent(id, claim, subdivision);
        problem.ifPresent(p -> refuse(player, p));
        return problem.isEmpty() && payments.canPay(player, rentals.termsFor(id, subdivision).orElseThrow().upfront());
    }

    private void rent(Player player) {
        Optional<Request.Rent> request = take(player, Request.Rent.class);
        Optional<Subdivision> subdivision = request.flatMap(r -> stillOffered(player, r));
        if (subdivision.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        Claim claim = context.claims().byId(request.get().claim()).orElseThrow();
        if (!mayRent(player, claim, subdivision.get())) {
            return;
        }
        support.whenDone(player, rentals.firstFilledContainer(claim, subdivision.get()), filled -> {
            if (filled.isPresent()) {
                support.send(player, "aluguel.bau-cheio", unparsed("onde", filled.get().getBlockX() + ", "
                        + filled.get().getBlockY() + ", " + filled.get().getBlockZ()));
            } else {
                // Procurar os baús pode ter demorado, então tudo é verificado de novo.
                stillOffered(player, request.get()).ifPresentOrElse(place -> startContract(player, request.get().claim(), place),
                        () -> support.send(player, "nada-a-confirmar"));
            }
        });
    }

    /** A oferta pode ter mudado depois da pergunta. */
    private Optional<Subdivision> stillOffered(Player player, Request.Rent request) {
        return context.claims().byId(request.claim()).flatMap(claim -> claim.subdivision(request.subdivision()))
                .filter(place -> rentals.termsFor(player.getUniqueId(), place).equals(Optional.of(request.terms())));
    }

    private void startContract(Player player, long claimId, Subdivision subdivision) {
        Claim claim = context.claims().byId(claimId).orElseThrow();
        if (mayRent(player, claim, subdivision)) {
            support.whenDone(player, rentals.rent(player.getUniqueId(), claim, subdivision), rental ->
                    support.send(player, "aluguel.alugou", unparsed("lugar", RentalService.describe(claim, rental)),
                            unparsed("prazo", Durations.text(rental.terms().period()))));
        }
    }

    /** @param number o número da proposta, ou {@code null} para a única que houver */
    private void proposalFor(Player player, @Nullable Long number, BiConsumer<Player, Rental> handler) {
        List<Rental> found = rentals.proposalsFor(player.getUniqueId()).stream()
                .filter(proposal -> number == null || proposal.id() == number).toList();
        if (found.isEmpty()) {
            refuse(player, RentalService.Problem.NO_PROPOSAL);
        } else if (found.size() > 1) {
            own(player);
        } else {
            handler.accept(player, found.getFirst());
        }
    }

    private void refuseProposal(Player player, Rental proposal) {
        context.claims().byId(proposal.claim()).ifPresent(claim -> support.whenDone(player, rentals.refuse(claim, proposal),
                ignored -> support.send(player, "aluguel.recusou", unparsed("lugar", RentalService.describe(claim, proposal)))));
    }

    private void pay(Player player) {
        ownRentalHere(player, (claim, rental) -> {
            Optional<RentalService.Problem> problem = rentals.checkPay(rental);
            if (problem.isPresent()) {
                refuse(player, problem.get());
            } else if (payments.canPay(player, rental.due())) {
                support.whenDone(player, rentals.pay(claim, rental), paid -> support.send(player, "aluguel.pagou",
                        unparsed("lugar", RentalService.describe(claim, rental)), unparsed("preco", payments.format(rental.due())),
                        unparsed("data", CommandSupport.date(paid.paidUntil()))));
            }
        });
    }

    private void setAutomatic(Player player, boolean automatic) {
        openRentalHere(player, (claim, rental) -> support.whenDone(player, rentals.setAutomatic(claim, rental, automatic),
                ignored -> support.send(player, automatic ? "aluguel.automatico.ligado" : "aluguel.automatico.desligado",
                        unparsed("lugar", RentalService.describe(claim, rental)))));
    }

    private void authorize(Player player, String name, @Nullable String time) {
        Optional<Duration> duration = Optional.ofNullable(time).flatMap(Durations::parse);
        if (time != null && duration.filter(d -> d.compareTo(Duration.ofMinutes(1)) >= 0
                && d.compareTo(Duration.ofDays(365)) <= 0).isEmpty()) {
            support.send(player, "aluguel.tempo-invalido");
            return;
        }
        openRentalHere(player, (claim, rental) -> support.target(player, name, claim.members().keySet()).ifPresent(target -> {
            if (!rental.terms().sharing()) {
                support.send(player, "aluguel.nao-divide");
            } else if (target.equals(rental.tenant()) || claim.isOwnedBy(target)) {
                support.send(player, "aluguel.autorizar-outro");
            } else {
                Instant until = duration.map(Instant.now()::plus).orElse(Rental.FOREVER);
                support.whenDone(player, rentals.authorize(claim, rental, target, until), ignored -> support.send(player,
                        time == null ? "aluguel.autorizado" : "aluguel.autorizado-por", unparsed("jogador", support.name(target)),
                        unparsed("lugar", RentalService.describe(claim, rental)),
                        unparsed("tempo", Durations.text(duration.orElse(Duration.ZERO)))));
            }
        }));
    }

    private void revoke(Player player, String name) {
        openRentalHere(player, (claim, rental) -> support.target(player, name, rental.guests().keySet()).ifPresent(target -> {
            if (!rental.guests().containsKey(target)) {
                support.send(player, "aluguel.sem-acesso", unparsed("jogador", support.name(target)));
                return;
            }
            support.whenDone(player, rentals.authorize(claim, rental, target, null), ignored -> support.send(player,
                    "aluguel.desautorizado", unparsed("jogador", support.name(target)),
                    unparsed("lugar", RentalService.describe(claim, rental))));
        }));
    }

    private void askToFinish(Player player) {
        ownRentalHere(player, (claim, rental) -> {
            if (rental.status() != RentalStatus.CLOSING) {
                support.send(player, "aluguel.ainda-vale");
                return;
            }
            requests.ask(player.getUniqueId(), new Request.Finish(claim.id(), rental.subdivision(), rental.id()));
            support.ask(player, "aluguel.entregar", unparsed("lugar", RentalService.describe(claim, rental)));
        });
    }

    private void finish(Player player) {
        take(player, Request.Finish.class).flatMap(r -> find(r.claim(), r.subdivision(), r.rental()))
                .ifPresentOrElse(rental -> {
                    Claim claim = context.claims().byId(rental.claim()).orElseThrow();
                    support.whenDone(player, rentals.finish(claim, rental, player.getUniqueId()), stored ->
                            support.send(player, "aluguel.entregou", unparsed("lugar", RentalService.describe(claim, rental))));
                }, () -> support.send(player, "nada-a-confirmar"));
    }

    private void collect(Player player) {
        int before = rentals.storage().count(player.getUniqueId());
        int inReview = rentals.storage().inReview(player.getUniqueId());
        if (inReview > 0) {
            support.send(player, "aluguel.guarda-volumes.em-conferencia", unparsed("quantidade", String.valueOf(inReview)));
        }
        if (before == 0) {
            if (inReview == 0) {
                support.send(player, "aluguel.guarda-volumes.vazio");
            }
            return;
        }
        support.whenDone(player, rentals.storage().deliver(player), left -> support.send(player,
                left == 0 ? "aluguel.guarda-volumes.tudo" : "aluguel.guarda-volumes.parte",
                unparsed("quantidade", String.valueOf(left))));
    }

    /** O contrato do lugar em que o jogador está, se for dele. */
    private void ownRentalHere(Player player, BiConsumer<Claim, Rental> handler) {
        rentalHere(player, (claim, rental) -> {
            if (rental.tenant().equals(player.getUniqueId())) {
                handler.accept(claim, rental);
            } else {
                support.send(player, "aluguel.nao-e-seu");
            }
        });
    }

    /** Como {@link #ownRentalHere}, só para contratos que ainda não acabaram. */
    private void openRentalHere(Player player, BiConsumer<Claim, Rental> handler) {
        ownRentalHere(player, (claim, rental) -> {
            if (rental.status() == RentalStatus.CLOSING) {
                refuse(player, RentalService.Problem.CLOSING);
            } else {
                handler.accept(claim, rental);
            }
        });
    }

    private void rentalHere(Player player, BiConsumer<Claim, Rental> handler) {
        support.claimHere(player).ifPresent(claim -> support.subdivisionHere(player, claim).ifPresent(subdivision ->
                rentals.rental(subdivision).ifPresentOrElse(rental -> handler.accept(claim, rental),
                        () -> support.send(player, "aluguel.sem-contrato", unparsed("subterreno", subdivision.name())))));
    }

    private Optional<Rental> find(long claim, long subdivision, long rental) {
        return context.claims().byId(claim).flatMap(c -> c.subdivision(subdivision)).flatMap(rentals::rental)
                .filter(found -> found.id() == rental);
    }

    // Os dois

    private void askToCancel(Player player) {
        rentalHere(player, (claim, rental) -> {
            Optional<Ending> ending = ending(player, claim, rental);
            if (ending.isEmpty()) {
                support.send(player, "aluguel.nao-e-seu");
                return;
            }
            if (rental.status() == RentalStatus.CLOSING) {
                refuse(player, RentalService.Problem.CLOSING);
                return;
            }
            RentalService.Settlement settlement = rentals.settlement(rental, ending.get());
            requests.ask(player.getUniqueId(), new Request.Cancel(claim.id(), rental.subdivision(), rental.id()));
            support.ask(player, ending.get() == Ending.TENANT ? "aluguel.cancelar.inquilino" : "aluguel.cancelar.dono",
                    unparsed("lugar", RentalService.describe(claim, rental)), unparsed("jogador", support.name(rental.tenant())),
                    unparsed("preco", payments.format(settlement.refund())),
                    unparsed("retido", payments.format(settlement.retained())),
                    unparsed("caucao", payments.format(settlement.returned())));
        });
    }

    private void cancel(Player player) {
        Optional<Rental> rental = take(player, Request.Cancel.class).flatMap(r -> find(r.claim(), r.subdivision(), r.rental()));
        if (rental.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        Claim claim = context.claims().byId(rental.get().claim()).orElseThrow();
        ending(player, claim, rental.get()).ifPresentOrElse(ending -> support.whenDone(player,
                rentals.close(claim, rental.get(), ending, player.getUniqueId()), problem -> problem.ifPresentOrElse(
                        p -> refuse(player, p), () -> support.send(player, "aluguel.cancelado",
                                unparsed("lugar", RentalService.describe(claim, rental.get()))))),
                () -> support.send(player, "aluguel.nao-e-seu"));
    }

    /** Em nome de quem o jogador pode terminar o contrato, se puder. */
    private Optional<Ending> ending(Player player, Claim claim, Rental rental) {
        UUID id = player.getUniqueId();
        if (rental.tenant().equals(id)) {
            return Optional.of(Ending.TENANT);
        }
        if (claim.isOwnedBy(id)) {
            return Optional.of(Ending.OWNER);
        }
        return support.isAtLeast(player, claim, ClaimRole.OWNER) ? Optional.of(Ending.ADMINISTRATION) : Optional.empty();
    }

    private void refuse(Player player, RentalService.Problem problem) {
        support.send(player, "aluguel.problema." + switch (problem) {
            case NOT_OFFERED -> "sem-oferta";
            case NO_PROPOSAL -> "sem-proposta";
            case PLEDGED -> "comprometido";
            case TAKEN -> "ocupado";
            case OWN -> "seu";
            case TOO_MANY -> "muitos";
            case TOO_FAR_AHEAD -> "adiantado";
            case NOT_RENEWABLE -> "sem-renovacao";
            case CLOSING -> "encerrando";
            case OWNER_CANNOT_REFUND -> "sem-devolucao";
        }, unparsed("maximo", String.valueOf(problem == RentalService.Problem.TOO_MANY
                ? limits().maxPerPlayer() : limits().maxAhead())));
    }

    private <T extends Request> Optional<T> take(Player player, Class<T> kind) {
        return requests.take(player.getUniqueId()).filter(kind::isInstance).map(kind::cast);
    }

    private RentalSettings limits() {
        return context.settings().get().rental();
    }
}
