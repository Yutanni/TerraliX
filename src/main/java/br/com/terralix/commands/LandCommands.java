package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimProblem;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.ProblemText;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.claims.selection.SelectionListener;
import br.com.terralix.config.Settings;
import br.com.terralix.economy.Payments;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** O que muda o terreno em si: tamanho, nível, proprietário e abandono. */
public final class LandCommands implements CommandGroup {

    /** Para onde o terreno cresce ou de onde ele encolhe. */
    private enum Side {
        NORTE(0, 1, 0, 0), SUL(0, 0, 0, 1), OESTE(1, 0, 0, 0), LESTE(0, 0, 1, 0), TODOS(1, 1, 1, 1);

        private final int minX;
        private final int minZ;
        private final int maxX;
        private final int maxZ;

        Side(int minX, int minZ, int maxX, int maxZ) {
            this.minX = minX;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxZ = maxZ;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Side facing(Player player) {
            BlockFace face = player.getFacing();
            return switch (face) {
                case NORTH -> NORTE;
                case SOUTH -> SUL;
                case WEST -> OESTE;
                default -> LESTE;
            };
        }

        /** @return a nova área, ou {@code null} se ela sumiria */
        @Nullable ClaimArea move(ClaimArea area, int blocks) {
            int newMinX = area.minX() - blocks * minX;
            int newMinZ = area.minZ() - blocks * minZ;
            int newMaxX = area.maxX() + blocks * maxX;
            int newMaxZ = area.maxZ() + blocks * maxZ;
            return newMinX > newMaxX || newMinZ > newMaxZ
                    ? null
                    : new ClaimArea(area.world(), newMinX, newMinZ, newMaxX, newMaxZ);
        }
    }

    private sealed interface Request {

        long claim();

        record Abandon(long claim) implements Request {
        }

        record LevelUp(long claim, int level) implements Request {
        }

        record Transfer(long claim, UUID to) implements Request {
        }
    }

    /** O dono já confirmou; falta quem vai receber aceitar. */
    private record Offer(long claim, UUID from) {
    }

    private static final int MAX_STEP = 1_000;
    private static final List<String> SIDES = Arrays.stream(Side.values()).map(Side::id).toList();

    private final Confirmations<Request> requests = new Confirmations<>(Duration.ofSeconds(30));
    private final Confirmations<Offer> offers = new Confirmations<>(Duration.ofMinutes(2));
    private final CommandSupport support;
    private final ClaimService claims;
    private final InviteService invites;
    private final ClaimHighlights highlights;
    private final ProblemText problems;
    private final Payments payments;
    private final Activities activities;
    private final PlayerNames names;
    private final Supplier<Settings> settings;

    public LandCommands(CommandSupport support, ClaimService claims, InviteService invites, ClaimHighlights highlights,
                        ProblemText problems, Payments payments, Activities activities, PlayerNames names,
                        Supplier<Settings> settings) {
        this.support = support;
        this.claims = claims;
        this.invites = invites;
        this.highlights = highlights;
        this.problems = problems;
        this.payments = payments;
        this.activities = activities;
        this.names = names;
        this.settings = settings;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                resize("expandir", 1),
                resize("reduzir", -1),
                action("evoluir", Permissions.CLAIM_LEVEL_UP, support.player(this::askToLevelUp))
                        .then(action("confirmar", Permissions.CLAIM_LEVEL_UP, support.player(this::levelUp))),
                action("transferir", Permissions.CLAIM_TRANSFER, support.usage("/terreno transferir <jogador>"))
                        .then(support.playerName().executes(support.run(
                                (p, c) -> askToTransfer(p, getString(c, "jogador")))))
                        .then(action("confirmar", Permissions.CLAIM_TRANSFER, support.player(this::offer))),
                // Quem recebe só precisa poder ter terrenos.
                action("transferencia", Permissions.CLAIM_CREATE,
                        support.usage("/terreno transferencia <aceitar|recusar>"))
                        .then(action("aceitar", Permissions.CLAIM_CREATE, support.player(this::acceptOffer)))
                        .then(action("recusar", Permissions.CLAIM_CREATE, support.player(this::declineOffer))),
                action("abandonar", Permissions.CLAIM_ABANDON, support.player(this::askToAbandon))
                        .then(action("confirmar", Permissions.CLAIM_ABANDON, support.player(this::abandon))));
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> adminNodes() {
        return List.of(
                action("abandonados", Permissions.ADMIN_RESTORE, support.player(this::listAbandoned)),
                action("restaurar", Permissions.ADMIN_RESTORE, support.usage("/terreno admin restaurar <id>"))
                        .then(argument("id", longArg(1)).executes(support.run(
                                (p, c) -> restore(p, getLong(c, "id"))))));
    }

    // Tamanho

    private LiteralArgumentBuilder<CommandSourceStack> resize(String name, int direction) {
        return action(name, Permissions.CLAIM_RESIZE, support.usage("/terreno " + name + " <blocos> [direção]"))
                .then(argument("blocos", integer(1, MAX_STEP))
                        .executes(support.run((p, c) -> resize(p, Side.facing(p), direction * getInteger(c, "blocos"))))
                        .then(choice("direcao", SIDES).executes(support.run((p, c) -> {
                            int index = SIDES.indexOf(getString(c, "direcao").toLowerCase(Locale.ROOT));
                            if (index < 0) {
                                support.send(p, "terreno.tamanho.direcao", unparsed("direcoes", support.words(SIDES)));
                            } else {
                                resize(p, Side.values()[index], direction * getInteger(c, "blocos"));
                            }
                        }))));
    }

    private void resize(Player player, Side side, int blocks) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            ClaimArea area = side.move(claim.area(), blocks);
            if (area == null) {
                support.send(player, "terreno.tamanho.sumiria");
                return;
            }
            Optional<ClaimProblem> problem = claims.checkResize(claim, area);
            if (problem.isPresent()) {
                support.send(player, "terreno.tamanho.recusado",
                        component("motivo", problems.of(problem.get(), area, claim.owner(), settings.get().limits(claim))));
                if (problem.get() == ClaimProblem.OVERLAPS) {
                    highlights.show(player, SelectionListener.outlines(player, claims.overlapping(area)));
                }
                return;
            }
            double price = payments.price(settings.get().economy().expandPerBlock()
                    * Math.max(0, area.blocks() - claim.area().blocks()));
            if (!payments.canPay(player, price)) {
                return;
            }
            support.whenDone(player, payments.pay(player.getUniqueId(), price,
                    () -> claims.resize(claim, area, player.getUniqueId())), ignored -> {
                payments.sendReceipt(player, price);
                support.send(player, blocks > 0 ? "terreno.tamanho.expandido" : "terreno.tamanho.reduzido",
                        unparsed("terreno", claim.name()), unparsed("blocos", String.valueOf(area.blocks())),
                        unparsed("largura", String.valueOf(area.width())),
                        unparsed("comprimento", String.valueOf(area.length())));
                claims.byId(claim.id()).ifPresent(changed ->
                        highlights.show(player, SelectionListener.outlines(player, List.of(changed))));
            });
        });
    }

    // Nível

    private void askToLevelUp(Player player) {
        ownClaimHere(player).ifPresent(claim -> {
            Settings.Level current = settings.get().level(claim.level());
            if (claim.level() >= settings.get().levels().size()) {
                support.send(player, "terreno.nivel.maximo", unparsed("nivel", current.name()));
                return;
            }
            Settings.Level next = settings.get().level(claim.level() + 1);
            support.send(player, "terreno.nivel.proximo", unparsed("nivel", current.name()),
                    unparsed("proximo", next.name()), unparsed("area", Settings.Level.text(next.maxArea())),
                    unparsed("membros", Settings.Level.text(next.maxMembers())),
                    unparsed("subterrenos", Settings.Level.text(next.maxSubdivisions())));
            if (meets(player, claim, next)) {
                requests.ask(player.getUniqueId(), new Request.LevelUp(claim.id(), claim.level() + 1));
                double price = payments.price(next.price());
                support.ask(player, price > 0 ? "terreno.nivel.confirmar-pago" : "terreno.nivel.confirmar",
                        unparsed("proximo", next.name()), unparsed("experiencia", String.valueOf(next.experience())),
                        unparsed("preco", payments.format(price)));
            }
        });
    }

    private void levelUp(Player player) {
        Optional<Claim> found = take(player, Request.LevelUp.class)
                .flatMap(request -> claims.byId(request.claim()).filter(claim -> claim.level() + 1 == request.level()))
                .filter(claim -> claim.isOwnedBy(player.getUniqueId())
                        && claim.level() < settings.get().levels().size());
        if (found.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        Claim claim = found.get();
        Settings.Level next = settings.get().level(claim.level() + 1);
        if (!meets(player, claim, next)) {
            return;
        }
        // Paga antes de gravar, para não gastar a mesma experiência em outra coisa enquanto isso.
        player.giveExpLevels(-next.experience());
        support.whenDone(player, payments.pay(player.getUniqueId(), payments.price(next.price()),
                () -> claims.levelUp(claim, player.getUniqueId())).whenComplete((ignored, error) -> {
                    if (error != null) {
                        player.giveExpLevels(next.experience());
                    }
                }), ignored -> {
                    activities.record(Activity.CLAIM_LEVELED_UP, player.getUniqueId());
                    support.send(player, "terreno.nivel.sucesso", unparsed("terreno", claim.name()),
                            unparsed("nivel", next.name()));
                });
    }

    private boolean meets(Player player, Claim claim, Settings.Level next) {
        Duration missing = next.age().minus(Duration.between(claim.createdAt(), Instant.now()));
        if (missing.isPositive()) {
            support.send(player, "terreno.nivel.falta-tempo",
                    unparsed("dias", String.valueOf(Math.ceilDiv(missing.toMinutes(), Duration.ofDays(1).toMinutes()))));
        }
        boolean enoughExperience = player.getLevel() >= next.experience();
        if (!enoughExperience) {
            support.send(player, "terreno.nivel.falta-experiencia",
                    unparsed("experiencia", String.valueOf(next.experience())),
                    unparsed("atual", String.valueOf(player.getLevel())));
        }
        return payments.canPay(player, payments.price(next.price())) && enoughExperience && !missing.isPositive();
    }

    // Transferência

    private void askToTransfer(Player player, String name) {
        support.claimHere(player, ClaimRole.OWNER).ifPresent(claim -> {
            Player target = player.getServer().getPlayerExact(name);
            if (target == null || !player.canSee(target)) {
                support.send(player, "terreno.transferir.offline", unparsed("jogador", name));
            } else if (claim.isOwnedBy(target.getUniqueId())) {
                support.send(player, "terreno.transferir.ja-e-dono", unparsed("jogador", target.getName()));
            } else if (support.isNotTenant(player, claim, target.getUniqueId()) && canReceive(player, claim, target)) {
                requests.ask(player.getUniqueId(), new Request.Transfer(claim.id(), target.getUniqueId()));
                support.ask(player, "terreno.transferir.confirmar", unparsed("terreno", claim.name()),
                        unparsed("jogador", target.getName()));
            }
        });
    }

    private void offer(Player player) {
        Optional<Request.Transfer> request = take(player, Request.Transfer.class);
        Optional<Claim> claim = request.flatMap(r -> claims.byId(r.claim()))
                .filter(c -> support.isAtLeast(player, c, ClaimRole.OWNER));
        if (claim.isEmpty()) {
            support.send(player, "nada-a-confirmar");
            return;
        }
        Player target = player.getServer().getPlayer(request.orElseThrow().to());
        if (target == null) {
            support.send(player, "terreno.transferir.offline", unparsed("jogador", names.of(request.orElseThrow().to())));
            return;
        }
        offers.ask(target.getUniqueId(), new Offer(claim.get().id(), player.getUniqueId()));
        support.send(player, "terreno.transferir.aguardando", unparsed("jogador", target.getName()));
        support.send(target, "terreno.transferir.oferta", unparsed("jogador", player.getName()),
                unparsed("terreno", claim.get().name()),
                unparsed("blocos", String.valueOf(claim.get().area().blocks())));
    }

    private void acceptOffer(Player player) {
        Optional<Offer> offer = offers.take(player.getUniqueId());
        // Quem ofereceu pode ter perdido o terreno enquanto isso.
        Optional<Claim> found = offer.flatMap(o -> claims.byId(o.claim()).filter(c -> mayStillGive(player.getServer(), c, o)));
        if (found.isEmpty()) {
            support.send(player, "terreno.transferir.sem-oferta");
            return;
        }
        Claim claim = found.get();
        if (!support.isNotTenant(player, claim, player.getUniqueId()) || !canReceive(player, claim, player)) {
            return;
        }
        support.whenDone(player, claims.transfer(claim, player.getUniqueId(), offer.orElseThrow().from()), ignored -> {
            invites.forget(claim.id());
            activities.record(Activity.CLAIM_TRANSFERRED, claim.owner(), player.getUniqueId());
            support.send(player, "terreno.transferir.recebido", unparsed("terreno", claim.name()));
            Player from = player.getServer().getPlayer(offer.orElseThrow().from());
            if (from != null) {
                support.send(from, "terreno.transferir.sucesso", unparsed("terreno", claim.name()),
                        unparsed("jogador", player.getName()));
            }
        });
    }

    private boolean mayStillGive(Server server, Claim claim, Offer offer) {
        Player from = server.getPlayer(offer.from());
        return claim.isOwnedBy(offer.from()) || from != null && support.isAtLeast(from, claim, ClaimRole.OWNER);
    }

    private void declineOffer(Player player) {
        offers.take(player.getUniqueId()).ifPresentOrElse(offer -> {
            support.send(player, "terreno.transferir.recusou");
            Player from = player.getServer().getPlayer(offer.from());
            if (from != null) {
                support.send(from, "terreno.transferir.foi-recusado", unparsed("jogador", player.getName()));
            }
        }, () -> support.send(player, "terreno.transferir.sem-oferta"));
    }

    /** Avisa {@code viewer} se {@code target} não puder receber o terreno. */
    private boolean canReceive(Player viewer, Claim claim, Player target) {
        Optional<ClaimProblem> problem = claims.checkTransfer(claim, target.getUniqueId());
        problem.ifPresent(p -> support.send(viewer, "terreno.transferir.problema." + switch (p) {
            case TOO_MANY_CLAIMS -> "quantidade";
            case OVER_BALANCE -> "saldo";
            case NAME_TAKEN -> "nome";
            case PLEDGED -> "comprometido";
            default -> throw new IllegalStateException("Problema inesperado: " + p);
        }, unparsed("jogador", target.getName()), unparsed("terreno", claim.name())));
        return problem.isEmpty();
    }

    // Abandono

    private void askToAbandon(Player player) {
        support.claimHere(player, ClaimRole.OWNER).filter(claim -> support.isUnbound(player, claim)).ifPresent(claim -> {
            requests.ask(player.getUniqueId(), new Request.Abandon(claim.id()));
            support.ask(player, "terreno.abandonar.confirmar", unparsed("terreno", claim.name()),
                    unparsed("dias", String.valueOf(settings.get().claims().keepAbandoned().toDays())));
        });
    }

    private void abandon(Player player) {
        take(player, Request.Abandon.class).flatMap(request -> claims.byId(request.claim()))
                .filter(claim -> support.isAtLeast(player, claim, ClaimRole.OWNER) && support.isUnbound(player, claim))
                .ifPresentOrElse(claim -> support.whenDone(player, claims.abandon(claim, player.getUniqueId()), ignored -> {
                    invites.forget(claim.id());
                    support.send(player, "terreno.abandonar.sucesso", unparsed("terreno", claim.name()));
                }), () -> support.send(player, "nada-a-confirmar"));
    }

    private void listAbandoned(Player player) {
        support.whenDone(player, claims.abandoned(), abandoned -> {
            if (abandoned.isEmpty()) {
                support.send(player, "admin.abandonados.vazio");
                return;
            }
            support.send(player, "admin.abandonados.titulo", unparsed("quantidade", String.valueOf(abandoned.size())));
            abandoned.forEach(claim -> {
                World world = player.getServer().getWorld(claim.area().world());
                support.send(player, "admin.abandonados.linha", unparsed("id", String.valueOf(claim.id())),
                        unparsed("terreno", claim.name()), unparsed("dono", names.of(claim.owner())),
                        unparsed("mundo", world == null ? "?" : world.getName()),
                        unparsed("x", String.valueOf(claim.area().minX())), unparsed("z", String.valueOf(claim.area().minZ())),
                        component("restaurar", support.text("admin.abandonados.botao")
                                .clickEvent(ClickEvent.suggestCommand("/terreno admin restaurar " + claim.id()))));
            });
        });
    }

    private void restore(Player player, long id) {
        support.whenDone(player, claims.abandoned(), abandoned -> {
            Optional<Claim> found = abandoned.stream().filter(claim -> claim.id() == id).findFirst();
            if (found.isEmpty()) {
                support.send(player, "admin.abandonados.inexistente", unparsed("id", String.valueOf(id)));
                return;
            }
            support.whenDone(player, claims.restore(found.get(), player.getUniqueId()), restored ->
                    support.send(player, restored ? "admin.abandonados.restaurado" : "admin.abandonados.area-ocupada",
                            unparsed("terreno", claims.byId(id).map(Claim::name).orElse(found.get().name())),
                            unparsed("dono", names.of(found.get().owner()))));
        });
    }

    // Apoio

    private Optional<Claim> ownClaimHere(Player player) {
        return support.claimHere(player).filter(claim -> {
            boolean owner = claim.isOwnedBy(player.getUniqueId());
            if (!owner) {
                support.send(player, "terreno.nao-e-seu");
            }
            return owner;
        });
    }

    private <T extends Request> Optional<T> take(Player player, Class<T> kind) {
        return requests.take(player.getUniqueId()).filter(kind::isInstance).map(kind::cast);
    }
}
