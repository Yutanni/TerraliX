package br.com.terralix.commands;

import static br.com.terralix.commands.CommandSupport.choice;
import static br.com.terralix.commands.Subcommands.action;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.RuleSubject;
import br.com.terralix.permissions.member.MemberService;
import br.com.terralix.utils.PlayerNames;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Permissões por cargo e por jogador, no terreno inteiro ou em um subterreno. */
public final class PermissionCommands implements CommandGroup {

    /** Onde a regra vale. {@code subdivision} é nulo para o terreno inteiro. */
    private record Scope(Claim claim, @Nullable Subdivision subdivision) {
    }

    private static final String ALL = "tudo";
    private static final String ALLOW = "permitir";
    private static final String DENY = "negar";
    private static final String DEFAULT = "padrao";

    private static final List<String> ROLE_IDS = ClaimRole.CONFIGURABLE.stream().map(ClaimRole::id).toList();
    private static final List<String> ACTION_IDS =
            Stream.concat(Arrays.stream(ClaimAction.values()).map(ClaimAction::id), Stream.of(ALL)).toList();
    private static final List<ClaimAction> ALL_ACTIONS = List.of(ClaimAction.values());

    private final CommandSupport support;
    private final ClaimAccess access;
    private final MemberService members;
    private final PlayerNames names;

    public PermissionCommands(CommandSupport support, ClaimAccess access, MemberService members, PlayerNames names) {
        this.support = support;
        this.access = access;
        this.members = members;
        this.names = names;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(node(false));
    }

    /** {@code permissao}, no terreno inteiro ou no subterreno em que o jogador está. */
    LiteralArgumentBuilder<CommandSourceStack> node(boolean subdivision) {
        String prefix = subdivision ? "/terreno sub permissao " : "/terreno permissao ";
        return action("permissao", Permissions.CLAIM_PERMISSION, support.player(p -> show(p, subdivision)))
                .then(action("cargo", Permissions.CLAIM_PERMISSION,
                        support.usage(prefix + "cargo <cargo> <permissão|tudo> <permitir|negar|padrao>"))
                        .then(choice("cargo", ROLE_IDS).then(rule((player, context) ->
                                setForRole(player, subdivision, getString(context, "cargo"), context)))))
                .then(action("jogador", Permissions.CLAIM_PERMISSION,
                        support.usage(prefix + "jogador <jogador> <permissão|tudo> <permitir|negar|padrao>"))
                        .then(support.playerName().then(rule((player, context) ->
                                setForPlayer(player, subdivision, getString(context, "jogador"), context)))));
    }

    /** {@code autorizar} e {@code desautorizar}: tudo de uma vez, para um jogador em um subterreno. */
    List<LiteralArgumentBuilder<CommandSourceStack>> authorizationNodes() {
        return List.of(authorization("autorizar", true), authorization("desautorizar", null));
    }

    private LiteralArgumentBuilder<CommandSourceStack> authorization(String name, @Nullable Boolean allowed) {
        return action(name, Permissions.CLAIM_PERMISSION, support.usage("/terreno sub " + name + " <jogador>"))
                .then(support.playerName().executes(support.run((player, context) ->
                        scope(player, true).ifPresent(scope -> target(player, scope, getString(context, "jogador"))
                                .ifPresent(target -> set(player, scope, new RuleSubject.Player(target), ALL_ACTIONS,
                                        allowed, () -> support.send(player,
                                                allowed == null ? "sub.desautorizado" : "sub.autorizado",
                                                unparsed("jogador", names.of(target)),
                                                unparsed("subterreno", subdivisionName(scope)))))))));
    }

    /** Os dois últimos argumentos de uma regra: a permissão e o que fazer com ela. */
    private RequiredArgumentBuilder<CommandSourceStack, String> rule(
            BiConsumer<Player, CommandContext<CommandSourceStack>> handler) {
        return choice("permissao", ACTION_IDS)
                .then(choice("valor", List.of(ALLOW, DENY, DEFAULT)).executes(support.run(handler)));
    }

    private void show(Player player, boolean inSubdivision) {
        scope(player, inSubdivision).ifPresent(scope -> {
            Claim claim = scope.claim();
            Subdivision subdivision = scope.subdivision();
            support.send(player, "permissao.titulo", unparsed("lugar", placeName(scope)));
            if (subdivision != null && subdivision.restricted()) {
                support.send(player, "sub.info.restrito");
            }
            for (ClaimRole role : ClaimRole.CONFIGURABLE) {
                support.send(player, "permissao.linha", component("alvo", support.roleName(role)),
                        component("permissoes", support.actions(action -> access.roleAllows(claim, subdivision, role, action))));
            }
            Set<UUID> individual = new HashSet<>(claim.rules().players());
            if (subdivision != null) {
                individual.addAll(subdivision.rules().players());
            }
            individual.stream().sorted((a, b) -> names.of(a).compareToIgnoreCase(names.of(b))).forEach(id ->
                    support.send(player, "permissao.linha", component("alvo", Component.text(names.of(id))),
                            component("permissoes", support.actions(action -> access.allows(claim, subdivision, id, action)))));
        });
    }

    private void setForRole(Player player, boolean inSubdivision, String roleId, CommandContext<CommandSourceStack> context) {
        Optional<ClaimRole> role = ClaimRole.byId(roleId).filter(ClaimRole.CONFIGURABLE::contains);
        if (role.isEmpty()) {
            support.send(player, "membro.cargo-desconhecido", unparsed("cargos", support.words(ROLE_IDS)));
            return;
        }
        scope(player, inSubdivision).ifPresent(scope -> set(player, scope, new RuleSubject.Role(role.get()),
                support.roleName(role.get()), context));
    }

    private void setForPlayer(Player player, boolean inSubdivision, String name, CommandContext<CommandSourceStack> context) {
        scope(player, inSubdivision).ifPresent(scope -> target(player, scope, name).ifPresent(target ->
                set(player, scope, new RuleSubject.Player(target), Component.text(names.of(target)), context)));
    }

    private void set(Player player, Scope scope, RuleSubject subject, Component subjectName,
                     CommandContext<CommandSourceStack> context) {
        String actionId = getString(context, "permissao");
        String value = getString(context, "valor");
        List<ClaimAction> actions = actionId.equalsIgnoreCase(ALL)
                ? ALL_ACTIONS
                : ClaimAction.byId(actionId).map(List::of).orElse(List.of());
        if (actions.isEmpty()) {
            support.send(player, "permissao.desconhecida", unparsed("permissoes", support.words(ACTION_IDS)));
            return;
        }
        if (!List.of(ALLOW, DENY, DEFAULT).contains(value)) {
            support.send(player, "permissao.valor-desconhecido");
            return;
        }
        Boolean allowed = value.equals(DEFAULT) ? null : Boolean.valueOf(value.equals(ALLOW));
        set(player, scope, subject, actions, allowed, () -> support.send(player, "permissao.mudou-" + value,
                component("alvo", subjectName), unparsed("permissao", support.commandWord(actionId)), unparsed("lugar", placeName(scope))));
    }

    /** Verifica se o jogador pode mudar as regras do alvo e grava. */
    private void set(Player player, Scope scope, RuleSubject subject, Collection<ClaimAction> actions,
                     @Nullable Boolean allowed, Runnable success) {
        Claim claim = scope.claim();
        ClaimRole role = switch (subject) {
            case RuleSubject.Role(ClaimRole of) -> of;
            case RuleSubject.Player(UUID id) -> claim.roleOf(id);
        };
        if (scope.subdivision() != null && !support.isVacant(player, scope.subdivision())) {
            return;
        }
        if (!access.manages(player, claim, role)) {
            support.send(player, "membro.cargo-alto", component("cargo", support.roleName(role)));
            return;
        }
        // Sem isto, um administrador daria a um amigo o que o dono tirou dele. "Padrão" também
        // pode devolver uma permissão que foi negada.
        boolean mayGrant = !Boolean.FALSE.equals(allowed);
        if (mayGrant && !access.isAtLeast(player, claim, ClaimRole.OWNER) && !actions.stream()
                .allMatch(action -> access.allows(claim, scope.subdivision(), player.getUniqueId(), action))) {
            support.send(player, "permissao.voce-nao-tem");
            return;
        }
        support.whenDone(player, members.setRules(claim, scope.subdivision(), subject, actions, allowed,
                player.getUniqueId()), ignored -> success.run());
    }

    private Optional<Scope> scope(Player player, boolean inSubdivision) {
        Optional<Claim> claim = support.claimHere(player, ClaimRole.MODERATOR);
        return inSubdivision
                ? claim.flatMap(c -> support.subdivisionHere(player, c).map(s -> new Scope(c, s)))
                : claim.map(c -> new Scope(c, null));
    }

    private Optional<UUID> target(Player player, Scope scope, String name) {
        Set<UUID> known = new HashSet<>(scope.claim().members().keySet());
        known.addAll(scope.claim().rules().players());
        scope.claim().subdivisions().forEach(s -> known.addAll(s.rules().players()));
        return support.target(player, name, known);
    }

    private static String subdivisionName(Scope scope) {
        return scope.subdivision() == null ? "" : scope.subdivision().name();
    }

    private static String placeName(Scope scope) {
        return scope.subdivision() == null
                ? scope.claim().name()
                : scope.claim().name() + "/" + scope.subdivision().name();
    }
}
