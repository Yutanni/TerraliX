package br.com.terralix.commands;

import static br.com.terralix.commands.Subcommands.action;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.core.Context;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.PermissionRules;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * {@code /terreno quem}: todas as pessoas que podem alguma coisa onde o jogador está, do dono aos
 * bloqueados. Cada cargo explica o que faz quando o mouse passa por ele.
 */
public final class AccessCommands implements CommandGroup {

    /** Do maior para o menor. */
    private static final List<ClaimRole> ROLES = ClaimRole.ASSIGNABLE.reversed();
    private static final int MAX_NAMES = 12;

    private final CommandSupport support;
    private final Context context;
    private final RentalService rentals;

    public AccessCommands(CommandSupport support, Context context, RentalService rentals) {
        this.support = support;
        this.context = context;
        this.rentals = rentals;
    }

    @Override
    public List<LiteralArgumentBuilder<CommandSourceStack>> claimNodes() {
        return List.of(action("quem", Permissions.CLAIM_MEMBER, support.player(this::show)));
    }

    private void show(Player player) {
        support.claimHere(player, ClaimRole.MEMBER).ifPresent(claim -> {
            Location at = player.getLocation();
            Subdivision here = claim.equals(context.claims().at(at))
                    ? claim.subdivisionAt(at.getBlockX(), at.getBlockY(), at.getBlockZ()) : null;
            if (here != null && (here.leased() || here.restricted())) {
                showSubdivision(player, claim, here);
            } else {
                showClaim(player, claim, here);
            }
            if (support.isAtLeast(player, claim, ClaimRole.ADMIN)) {
                support.send(player, here != null && here.restricted() && !here.leased() ? "quem.botoes-sub" : "quem.botoes");
            }
        });
    }

    private void showClaim(Player player, Claim claim, @Nullable Subdivision here) {
        support.send(player, "quem.titulo", unparsed("lugar", claim.name()),
                unparsed("quantidade", String.valueOf(claim.members().size() + 1)));
        role(player, claim, here, ClaimRole.OWNER, List.of(claim.owner()));
        Map<ClaimRole, List<UUID>> byRole = claim.members().entrySet().stream().collect(Collectors.groupingBy(
                Map.Entry::getValue, Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
        List<Component> empty = new ArrayList<>();
        for (ClaimRole role : ROLES) {
            if (byRole.containsKey(role)) {
                role(player, claim, here, role, byRole.get(role));
            } else {
                empty.add(roleName(claim, here, role));
            }
        }
        Set<UUID> special = new HashSet<>(claim.rules().players());
        if (here != null) {
            special.addAll(here.rules().players());
        }
        people(player, "quem.regra-propria", special, id -> exception(claim, here, id));
        for (Subdivision subdivision : claim.subdivisions()) {
            rentals.rental(subdivision).ifPresent(rental -> support.send(player, "quem.inquilino",
                    unparsed("subterreno", subdivision.name()), component("nomes", names(List.of(rental.tenant()), this::name))));
        }
        people(player, "quem.convidados", claim.visiting().guests(), this::name);
        people(player, "quem.bloqueados", claim.visiting().blocked(), this::name);
        if (!empty.isEmpty()) {
            support.send(player, "quem.vazios", component("cargos",
                    Component.join(JoinConfiguration.commas(true), empty)));
        }
    }

    /** Um lugar restrito ou alugado não segue os cargos do terreno. */
    private void showSubdivision(Player player, Claim claim, Subdivision here) {
        support.send(player, here.leased() ? "quem.titulo-alugado" : "quem.titulo-restrito",
                unparsed("lugar", here.name()), unparsed("terreno", claim.name()));
        role(player, claim, here, ClaimRole.OWNER, List.of(claim.owner()));
        List<UUID> admins = claim.members().entrySet().stream().filter(e -> e.getValue() == ClaimRole.ADMIN)
                .map(Map.Entry::getKey).toList();
        if (!admins.isEmpty()) {
            role(player, claim, here, ClaimRole.ADMIN, admins);
        }
        UUID tenant = rentals.rental(here).map(Rental::tenant).orElse(null);
        if (tenant != null) {
            support.send(player, "quem.inquilino", unparsed("subterreno", here.name()),
                    component("nomes", names(List.of(tenant), id -> exception(claim, here, id))));
        }
        people(player, "quem.autorizados", here.rules().allowedPlayers().stream()
                .filter(id -> !id.equals(tenant)).collect(Collectors.toSet()), id -> exception(claim, here, id));
    }

    private void role(Player player, Claim claim, @Nullable Subdivision here, ClaimRole role, List<UUID> people) {
        support.send(player, "quem.cargo." + role.id(), component("cargo", roleName(claim, here, role)),
                component("nomes", names(people, claim.rules().players().isEmpty() ? this::name
                        : id -> isExceptional(claim.rules(), id) ? support.text("quem.nome-regra", unparsed("jogador", support.name(id)))
                                : name(id))));
    }

    private static boolean isExceptional(PermissionRules rules, UUID player) {
        return rules.players().contains(player);
    }

    /** O cargo, com tudo o que ele pode fazer aqui para quem passa o mouse. */
    private Component roleName(Claim claim, @Nullable Subdivision here, ClaimRole role) {
        return hover(support.roleName(role), action -> context.access().roleAllows(claim, here, role, action));
    }

    private Component exception(Claim claim, @Nullable Subdivision here, UUID player) {
        return hover(name(player), action -> context.access().allows(claim, here, player, action));
    }

    private Component hover(Component text, Predicate<ClaimAction> allowed) {
        return text.hoverEvent(support.text("quem.pode", component("permissoes", support.actions(allowed))));
    }

    private Component name(UUID player) {
        return support.text(context.server().getPlayer(player) != null ? "quem.nome-aqui" : "quem.nome",
                unparsed("jogador", support.name(player)));
    }

    private void people(Player player, String key, Collection<UUID> people, Function<UUID, Component> name) {
        if (!people.isEmpty()) {
            support.send(player, key, component("nomes", names(people, name)),
                    unparsed("quantidade", String.valueOf(people.size())));
        }
    }

    private Component names(Collection<UUID> people, Function<UUID, Component> name) {
        List<Component> shown = people.stream().sorted(Comparator.comparing(support::name, String.CASE_INSENSITIVE_ORDER))
                .limit(MAX_NAMES).map(name).collect(Collectors.toCollection(ArrayList::new));
        if (people.size() > MAX_NAMES) {
            shown.add(support.text("quem.mais", unparsed("quantidade", String.valueOf(people.size() - MAX_NAMES))));
        }
        return Component.join(JoinConfiguration.commas(true), shown);
    }
}
