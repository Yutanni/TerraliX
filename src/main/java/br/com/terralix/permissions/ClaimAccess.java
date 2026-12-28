package br.com.terralix.permissions;

import br.com.terralix.admin.BypassService;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.config.Settings;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Único lugar que decide quem pode agir em um terreno e quem pode administrá-lo. */
public final class ClaimAccess {

    public enum Decision {
        ALLOWED,
        /** Permitido só por causa do bypass, e por isso vai para a auditoria. */
        BYPASSED,
        DENIED
    }

    /** O que o dono e os administradores do terreno fazem em um lugar alugado: abrir portas. */
    private static final Set<ClaimAction> LANDLORD = Set.of(ClaimAction.DOOR, ClaimAction.REDSTONE);

    /** Quem está em uma visita guiada, e em qual terreno. */
    private final Map<UUID, Long> viewers = new HashMap<>();
    private final BypassService bypass;
    private final Supplier<Settings> settings;

    public ClaimAccess(BypassService bypass, Supplier<Settings> settings) {
        this.bypass = bypass;
        this.settings = settings;
    }

    /** Decide uma ação na posição em que ela acontece, que pode estar em uma subdivisão. */
    public Decision decide(Player player, Claim claim, Location location, ClaimAction action) {
        Subdivision subdivision =
                claim.subdivisionAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        Long viewing = viewers.get(player.getUniqueId());
        if (viewing != null && viewing == claim.id()) {
            return action == ClaimAction.DOOR && (subdivision == null || !subdivision.leased())
                    ? Decision.ALLOWED : Decision.DENIED;
        }
        if (allows(claim, subdivision, player.getUniqueId(), action)) {
            return Decision.ALLOWED;
        }
        return bypass.isActive(player) ? Decision.BYPASSED : Decision.DENIED;
    }

    /** No modo de visualização, a pessoa abre portas para conhecer o terreno e não mexe em mais nada, nem com o bypass. */
    public void startViewing(UUID player, Claim claim) {
        viewers.put(player, claim.id());
    }

    public void stopViewing(UUID player) {
        viewers.remove(player);
    }

    /**
     * A permissão de um jogador, sem contar o bypass. Vale a primeira resposta: proprietário,
     * bloqueio, regras da subdivisão, regras do terreno e, por fim, o padrão do cargo no config.yml. Em cada
     * lugar, a regra individual vem antes da regra do cargo.
     */
    public boolean allows(Claim claim, @Nullable Subdivision subdivision, UUID player, ClaimAction action) {
        ClaimRole role = claim.roleOf(player);
        if (subdivision != null && subdivision.leased()) {
            return leasedAllows(subdivision, player, role, action);
        }
        if (role == ClaimRole.OWNER) {
            return true;
        }
        if (claim.visiting().blocked().contains(player)) {
            return false;
        }
        RuleSubject individual = new RuleSubject.Player(player);
        if (subdivision != null) {
            Boolean rule = subdivision.rules().get(individual, action);
            if (rule == null) {
                // Vem antes da regra individual do terreno: o que é da subdivisão tem prioridade.
                rule = subdivisionRole(subdivision, role, action);
            }
            if (rule != null) {
                return rule;
            }
        }
        Boolean rule = claim.rules().get(individual, action);
        return rule != null ? rule : roleAllows(claim, null, role, action);
    }

    /**
     * Em um lugar alugado só vale o que o contrato deu a cada um. Quem cuida do terreno pode entrar
     * para ver, mas não mexe em nada: quebrar um baú, por exemplo, seria um jeito de abri-lo.
     */
    private static boolean leasedAllows(Subdivision subdivision, @Nullable UUID player, ClaimRole role, ClaimAction action) {
        Boolean rule = player == null ? null : subdivision.rules().get(new RuleSubject.Player(player), action);
        return rule != null ? rule : role.isAtLeast(ClaimRole.ADMIN) && LANDLORD.contains(action);
    }

    /** A permissão de um cargo, sem contar regras individuais. */
    public boolean roleAllows(Claim claim, @Nullable Subdivision subdivision, ClaimRole role, ClaimAction action) {
        if (subdivision != null && subdivision.leased()) {
            return leasedAllows(subdivision, null, role, action);
        }
        if (role == ClaimRole.OWNER) {
            return true;
        }
        Boolean rule = subdivision == null ? null : subdivisionRole(subdivision, role, action);
        if (rule == null) {
            rule = claim.rules().get(new RuleSubject.Role(role), action);
        }
        return rule != null ? rule : settings.get().roleDefaults().get(role).contains(action);
    }

    /** O que a subdivisão diz sobre um cargo, ou {@code null} se ela segue o terreno. */
    private static @Nullable Boolean subdivisionRole(Subdivision subdivision, ClaimRole role, ClaimAction action) {
        Boolean rule = subdivision.rules().get(new RuleSubject.Role(role), action);
        if (rule == null && subdivision.restricted() && !role.isAtLeast(ClaimRole.ADMIN)) {
            return false;
        }
        return rule;
    }

    public boolean isBypassing(Player player) {
        return bypass.isActive(player);
    }

    /** Se o dono do terreno proibiu a entrada do jogador. */
    public boolean isBarred(Player player, Claim claim) {
        return claim.visiting().blocked().contains(player.getUniqueId()) && !bypass.isActive(player);
    }

    /**
     * Se um teleporte pode terminar no terreno: quem faz parte dele, os convidados, quem tem
     * permissões em um subterreno (como um inquilino), qualquer um se ele for público, ou quem está
     * sendo recebido por alguém que faz parte.
     *
     * @param host quem está recebendo o jogador, se houver
     */
    public boolean mayArrive(Player player, Claim claim, @Nullable UUID host) {
        return !isBarred(player, claim) && (claim.visiting().mode() == VisitRules.Mode.PUBLIC
                || isAtLeast(player, claim, ClaimRole.MEMBER)
                || claim.visiting().guests().contains(player.getUniqueId())
                || claim.subdivisions().stream().anyMatch(s -> s.rules().allowedPlayers().contains(player.getUniqueId()))
                || host != null && claim.roleOf(host).isAtLeast(ClaimRole.MEMBER));
    }

    /** Se o jogador administra o terreno como alguém do cargo {@code role}. O bypass vale por todos. */
    public boolean isAtLeast(Player player, Claim claim, ClaimRole role) {
        return claim.roleOf(player.getUniqueId()).isAtLeast(role) || bypass.isActive(player);
    }

    /**
     * Se o jogador pode mexer no cargo ou nas permissões de quem tem o cargo {@code target}. O
     * moderador só cuida de visitantes, e o administrador, de todos abaixo dele.
     */
    public boolean manages(Player player, Claim claim, ClaimRole target) {
        if (target == ClaimRole.OWNER) {
            return false;
        }
        return switch (claim.roleOf(player.getUniqueId())) {
            case OWNER -> true;
            case ADMIN -> target != ClaimRole.ADMIN || bypass.isActive(player);
            case MODERATOR -> target == ClaimRole.VISITOR || bypass.isActive(player);
            default -> bypass.isActive(player);
        };
    }
}
