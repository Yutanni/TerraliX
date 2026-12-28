package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.LongArgumentType.getLong;
import static com.mojang.brigadier.arguments.LongArgumentType.longArg;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Language;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.invite.Invite;
import br.com.terralix.permissions.invite.InviteNotifier;
import br.com.terralix.permissions.invite.InviteService;
import br.com.terralix.permissions.member.MemberService;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Membros, cargos e convites. */
public final class MemberCommands implements CommandGroup {

    private static final int HISTORY_SIZE = 10;
    private static final List<String> ROLE_IDS = ClaimRole.ASSIGNABLE.stream().map(ClaimRole::id).toList();

    private final Confirmations<Long> leaving = new Confirmations<>(Duration.ofSeconds(30));
    private final CommandSupport support;
    private final ClaimService claims;
    private final ClaimAccess access;
    private final MemberService members;
    private final InviteService invites;
    private final InviteNotifier notifier;
    private final PlayerNames names;
    private final Activities activities;
    private final Supplier<Settings> settings;

    public MemberCommands(CommandSupport support, ClaimService claims, ClaimAccess access, MemberService members,
                          InviteService invites, InviteNotifier notifier, PlayerNames names, Activities activities,
                          Supplier<Settings> settings) {
        this.support = support;
        this.claims = claims;
        this.access = access;
        this.members = members;
        this.invites = invites;
        this.notifier = notifier;
        this.names = names;
        this.activities = activities;
        this.settings = settings;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(
                action("membro", Permissions.CLAIM_MEMBER, member(this::list))
                        .then(action("listar", Permissions.CLAIM_MEMBER, member(this::list)))
                        .then(action("adicionar", Permissions.CLAIM_MEMBER,
                                support.usage("/terreno membro adicionar <jogador> [cargo]"))
                                .then(support.playerName()
                                        .executes(support.run(active((p, name) -> invite(p, name, ClaimRole.MEMBER.id()))))
                                        .then(choice("cargo", ROLE_IDS).executes(support.run((p, c) ->
                                                active((q, name) -> invite(q, name, getString(c, "cargo"))).accept(p, c))))))
                        .then(onPlayer("cancelar", this::cancelInvite))
                        .then(onPlayer("remover", this::remove))
                        .then(onPlayer("promover", (p, name) -> changeRole(p, name, ClaimRole::promoted, "membro.no-topo")))
                        .then(onPlayer("rebaixar", (p, name) -> changeRole(p, name, ClaimRole::demoted, "membro.no-fundo")))
                        .then(action("cargo", Permissions.CLAIM_MEMBER,
                                support.usage("/terreno membro cargo <jogador> <cargo>"))
                                .then(support.playerName().then(choice("cargo", ROLE_IDS).executes(support.run((p, c) ->
                                        active((q, name) -> role(q, getString(c, "cargo")).ifPresent(role ->
                                                changeRole(q, name, old -> Optional.of(role), ""))).accept(p, c))))))
                        .then(action("convites", Permissions.CLAIM_MEMBER, member(this::history))),
                action("convites", Permissions.CLAIM_INVITE, member(this::myInvites)),
                action("convite", Permissions.CLAIM_INVITE, member(this::myInvites))
                        .then(answer("aceitar", this::accept))
                        .then(answer("recusar", this::decline)),
                action("sair", Permissions.CLAIM_INVITE, member(this::askToLeave))
                        .then(action("confirmar", Permissions.CLAIM_INVITE, member(this::leave))));
    }

    /** {@code /trust} convida como construtor, e {@code /untrust} é o mesmo que remover o membro. */
    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> rootNodes() {
        return List.of(
                action("trust", Permissions.CLAIM_MEMBER, support.usage("/trust <jogador>"))
                        .then(support.playerName()
                                .executes(support.run(active((p, name) -> invite(p, name, ClaimRole.BUILDER.id()))))),
                action("untrust", Permissions.CLAIM_MEMBER, support.usage("/untrust <jogador>"))
                        .then(support.playerName().executes(support.run(active(this::remove)))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> onPlayer(String name, BiConsumer<Player, String> handler) {
        return action(name, Permissions.CLAIM_MEMBER, support.usage("/terreno membro " + name + " <jogador>"))
                .then(support.playerName().executes(support.run(active(handler))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> answer(String name, BiConsumer<Player, Invite> handler) {
        return action(name, Permissions.CLAIM_INVITE, member(this::myInvites))
                .then(argument("convite", longArg(1)).executes(support.run((player, context) -> {
                    if (isActive(player)) {
                        invites.find(getLong(context, "convite"), player.getUniqueId()).ifPresentOrElse(
                                invite -> handler.accept(player, invite),
                                () -> support.send(player, "convite.inexistente"));
                    }
                })));
    }

    // Só seguem se o módulo de membros estiver ligado.

    private Consumer<CommandSender> member(Consumer<Player> handler) {
        return support.player(player -> {
            if (isActive(player)) {
                handler.accept(player);
            }
        });
    }

    private BiConsumer<Player, CommandContext<CommandSourceStack>> active(
            BiConsumer<Player, String> handler) {
        return (player, context) -> {
            if (isActive(player)) {
                handler.accept(player, getString(context, "jogador"));
            }
        };
    }

    private boolean isActive(Player player) {
        if (!invites.isActive()) {
            support.send(player, "membro.desativado");
        }
        return invites.isActive();
    }

    // Membros

    private void list(Player player) {
        support.claimHere(player, ClaimRole.MEMBER).ifPresent(claim -> {
            support.send(player, "membro.listar.titulo", unparsed("terreno", claim.name()),
                    unparsed("quantidade", String.valueOf(claim.members().size())),
                    unparsed("maximo", Settings.Level.text(settings.get().limits(claim).maxMembers())));
            line(player, claim.owner(), ClaimRole.OWNER);
            claim.members().entrySet().stream()
                    .sorted(Map.Entry.<UUID, ClaimRole>comparingByValue(Comparator.reverseOrder())
                            .thenComparing(entry -> names.of(entry.getKey()), String.CASE_INSENSITIVE_ORDER))
                    .forEach(entry -> line(player, entry.getKey(), entry.getValue()));
            if (access.isAtLeast(player, claim, ClaimRole.ADMIN)) {
                invites.forClaim(claim.id()).forEach(invite -> support.send(player, "membro.listar.convidado",
                        unparsed("jogador", names.of(invite.player())),
                        component("cargo", support.roleName(invite.role()))));
            }
        });
    }

    private void line(Player viewer, UUID member, ClaimRole role) {
        support.send(viewer, "membro.listar.linha", unparsed("jogador", names.of(member)),
                component("cargo", support.roleName(role)));
    }

    private void remove(Player player, String name) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim ->
                memberNamed(player, claim, name).ifPresent(target -> {
                    if (!manages(player, claim, claim.roleOf(target)) || !support.isNotTenant(player, claim, target)) {
                        return;
                    }
                    support.whenDone(player, members.remove(claim, target, player.getUniqueId()), ignored -> {
                        invites.cancelFrom(claim.id(), target);
                        support.send(player, "membro.removido", unparsed("jogador", names.of(target)),
                                unparsed("terreno", claim.name()));
                        notifier.tell(target, "membro.voce-saiu", unparsed("terreno", claim.name()));
                    });
                }));
    }

    /** @param problem mensagem para quando {@code change} não tem para onde ir */
    private void changeRole(Player player, String name, Function<ClaimRole, Optional<ClaimRole>> change, String problem) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim ->
                memberNamed(player, claim, name).ifPresent(target -> {
                    ClaimRole current = claim.roleOf(target);
                    if (!manages(player, claim, current)) {
                        return;
                    }
                    Optional<ClaimRole> changed = change.apply(current);
                    if (changed.isEmpty()) {
                        support.send(player, problem, unparsed("jogador", names.of(target)),
                                component("cargo", support.roleName(current)));
                        return;
                    }
                    ClaimRole role = changed.get();
                    if (!manages(player, claim, role)) {
                        return;
                    }
                    support.whenDone(player, members.setRole(claim, target, role, player.getUniqueId()), ignored -> {
                        if (!role.isAtLeast(ClaimRole.ADMIN)) {
                            invites.cancelFrom(claim.id(), target);
                        }
                        support.send(player, "membro.cargo-mudou", unparsed("jogador", names.of(target)),
                                component("cargo", support.roleName(role)));
                        notifier.tell(target, "membro.voce-mudou", unparsed("terreno", claim.name()),
                                component("cargo", support.roleName(role)));
                    });
                }));
    }

    private void askToLeave(Player player) {
        support.claimHere(player).ifPresent(claim -> {
            ClaimRole role = claim.roleOf(player.getUniqueId());
            if (role == ClaimRole.OWNER) {
                support.send(player, "membro.sair.dono");
            } else if (role == ClaimRole.VISITOR) {
                support.send(player, "membro.sair.nao-participa");
            } else if (support.isNotTenant(player, claim, player.getUniqueId())) {
                leaving.ask(player.getUniqueId(), claim.id());
                support.ask(player, "membro.sair.confirmar", unparsed("terreno", claim.name()));
            }
        });
    }

    private void leave(Player player) {
        UUID id = player.getUniqueId();
        leaving.take(id).flatMap(claims::byId).filter(claim -> claim.members().containsKey(id)).ifPresentOrElse(
                claim -> support.whenDone(player, members.remove(claim, id, id), ignored -> {
                    invites.cancelFrom(claim.id(), id);
                    support.send(player, "membro.voce-saiu", unparsed("terreno", claim.name()));
                    notifier.tell(claim.owner(), "membro.saiu", unparsed("jogador", player.getName()),
                            unparsed("terreno", claim.name()));
                }),
                () -> support.send(player, "nada-a-confirmar"));
    }

    // Convites

    private void invite(Player player, String name, String roleId) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> role(player, roleId).ifPresent(role -> {
            if (!manages(player, claim, role)) {
                return;
            }
            support.target(player, name, claim.members().keySet()).ifPresent(target -> {
                Optional<InviteService.Problem> problem = invites.check(claim, target);
                if (problem.isPresent()) {
                    support.send(player, "convite.problema." + switch (problem.get()) {
                        case ALREADY_MEMBER -> "ja-participa";
                        case ALREADY_INVITED -> "ja-convidado";
                        case TOO_MANY_PENDING -> "muitos";
                        case MEMBERS_FULL -> "lotado";
                    }, unparsed("jogador", names.of(target)));
                    return;
                }
                support.whenDone(player, invites.send(claim, target, role, player.getUniqueId()), invite -> {
                    activities.record(Activity.PLAYER_INVITED, player.getUniqueId(), target);
                    support.send(player, "convite.enviado", unparsed("jogador", names.of(target)),
                            component("cargo", support.roleName(role)));
                    Player online = player.getServer().getPlayer(target);
                    if (online != null) {
                        notifier.show(online, invite);
                    } else {
                        support.send(player, "convite.offline");
                    }
                });
            });
        }));
    }

    private void cancelInvite(Player player, String name) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim -> {
            Optional<Invite> found = invites.forClaim(claim.id()).stream()
                    .filter(invite -> names.of(invite.player()).equalsIgnoreCase(name))
                    .findFirst();
            if (found.isEmpty()) {
                support.send(player, "convite.nao-enviado", unparsed("jogador", name));
            } else if (manages(player, claim, found.get().role())) {
                support.whenDone(player, invites.cancel(found.get()), ignored -> {
                    support.send(player, "convite.cancelado", unparsed("jogador", names.of(found.get().player())));
                    notifier.tell(found.get().player(), "convite.foi-cancelado", unparsed("terreno", claim.name()));
                });
            }
        });
    }

    private void history(Player player) {
        support.claimHere(player, ClaimRole.ADMIN).ifPresent(claim ->
                support.whenDone(player, invites.history(claim, HISTORY_SIZE), history -> {
                    if (history.isEmpty()) {
                        support.send(player, "convite.historico.vazio");
                        return;
                    }
                    support.send(player, "convite.historico.titulo", unparsed("terreno", claim.name()));
                    history.forEach(invite -> support.send(player, "convite.historico.linha",
                            unparsed("jogador", names.of(invite.player())),
                            unparsed("autor", names.of(invite.invitedBy())),
                            component("cargo", support.roleName(invite.role())),
                            component("estado", support.text("convite.estado." + switch (invite.status()) {
                                case PENDING -> "pendente";
                                case ACCEPTED -> "aceito";
                                case DECLINED -> "recusado";
                                case CANCELLED -> "cancelado";
                                case EXPIRED -> "expirado";
                            })),
                            unparsed("data", Language.current().shortDate(invite.createdAt()))));
                }));
    }

    private void myInvites(Player player) {
        List<Invite> mine = invites.forPlayer(player.getUniqueId());
        if (mine.isEmpty()) {
            support.send(player, "convite.nenhum");
        }
        mine.forEach(invite -> notifier.show(player, invite));
    }

    private void accept(Player player, Invite invite) {
        Claim claim = claims.byId(invite.claim()).orElseThrow();
        if (!invites.hasRoom(claim)) {
            support.send(player, "convite.sem-vaga", unparsed("terreno", claim.name()));
            return;
        }
        support.whenDone(player, invites.accept(invite), ignored -> {
            activities.record(Activity.MEMBER_JOINED, player.getUniqueId(), claim.owner());
            support.send(player, "convite.aceito", unparsed("terreno", claim.name()),
                    component("cargo", support.roleName(invite.role())));
            notifier.tell(invite.invitedBy(), "convite.foi-aceito", unparsed("jogador", player.getName()),
                    unparsed("terreno", claim.name()));
        });
    }

    private void decline(Player player, Invite invite) {
        String claim = claims.byId(invite.claim()).orElseThrow().name();
        support.whenDone(player, invites.decline(invite), ignored -> {
            support.send(player, "convite.recusado", unparsed("terreno", claim));
            notifier.tell(invite.invitedBy(), "convite.foi-recusado", unparsed("jogador", player.getName()),
                    unparsed("terreno", claim));
        });
    }

    // Apoio

    private Optional<UUID> memberNamed(Player player, Claim claim, String name) {
        Optional<UUID> found = claim.members().keySet().stream()
                .filter(id -> names.of(id).equalsIgnoreCase(name))
                .findFirst();
        if (found.isEmpty()) {
            support.send(player, names.of(claim.owner()).equalsIgnoreCase(name) ? "membro.e-o-dono" : "membro.nao-participa",
                    unparsed("jogador", name));
        }
        return found;
    }

    private boolean manages(Player player, Claim claim, ClaimRole role) {
        boolean allowed = access.manages(player, claim, role);
        if (!allowed) {
            support.send(player, "membro.cargo-alto", component("cargo", support.roleName(role)));
        }
        return allowed;
    }

    private Optional<ClaimRole> role(Player player, String id) {
        Optional<ClaimRole> role = ClaimRole.byId(id).filter(ClaimRole.ASSIGNABLE::contains);
        if (role.isEmpty()) {
            support.send(player, "membro.cargo-desconhecido", unparsed("cargos", support.words(ROLE_IDS)));
        }
        return role;
    }
}
