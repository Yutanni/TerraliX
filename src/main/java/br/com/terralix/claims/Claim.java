package br.com.terralix.claims;

import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.permissions.PermissionRules;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * Um terreno, com tudo o que a proteção precisa saber dele. Imutável: cada alteração cria outro
 * objeto, que substitui este no índice.
 *
 * @param members não inclui o proprietário
 * @param color   cor dos limites para quem olha o mapa, ou {@code null} para a cor comum
 * @param flags   só as regras que o dono mudou; as outras seguem o config.yml
 */
public record Claim(long id, UUID owner, ClaimArea area, String name, String description, Instant createdAt,
                    int level, Map<UUID, ClaimRole> members, PermissionRules rules, List<Subdivision> subdivisions,
                    VisitRules visiting, Extras extras, @Nullable String color, Map<ClaimFlag, Boolean> flags) {

    public Claim {
        members = Map.copyOf(members);
        subdivisions = List.copyOf(subdivisions);
        flags = Map.copyOf(flags);
    }

    /** Um terreno novo: nível 1, sem membros, regras nem subdivisões. */
    public Claim(long id, UUID owner, ClaimArea area, String name, String description, Instant createdAt) {
        this(id, owner, area, name, description, createdAt, 1, Map.of(), PermissionRules.NONE, List.of(),
                VisitRules.CLOSED, Extras.NONE, null, Map.of());
    }

    public boolean isOwnedBy(UUID player) {
        return owner.equals(player);
    }

    public ClaimRole roleOf(UUID player) {
        return isOwnedBy(player) ? ClaimRole.OWNER : members.getOrDefault(player, ClaimRole.VISITOR);
    }

    public @Nullable Subdivision subdivisionAt(int x, int y, int z) {
        for (Subdivision subdivision : subdivisions) {
            if (subdivision.box().contains(x, y, z)) {
                return subdivision;
            }
        }
        return null;
    }

    public Optional<Subdivision> subdivision(long subdivisionId) {
        return subdivisions.stream().filter(s -> s.id() == subdivisionId).findFirst();
    }

    public Claim withName(String newName) {
        return new Claim(id, owner, area, newName, description, createdAt, level, members, rules, subdivisions,
                visiting, extras, color, flags);
    }

    public Claim withDescription(String newDescription) {
        return new Claim(id, owner, area, name, newDescription, createdAt, level, members, rules, subdivisions,
                visiting, extras, color, flags);
    }

    public Claim withArea(ClaimArea newArea) {
        return new Claim(id, owner, newArea, name, description, createdAt, level, members, rules, subdivisions,
                visiting, extras, color, flags);
    }

    public Claim withVisiting(VisitRules newVisiting) {
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules, subdivisions,
                newVisiting, extras, color, flags);
    }

    public Claim withExtras(Extras newExtras) {
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules, subdivisions,
                visiting, newExtras, color, flags);
    }

    public Claim withColor(@Nullable String newColor) {
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules, subdivisions,
                visiting, extras, newColor, flags);
    }

    public Claim withLevel(int newLevel) {
        return new Claim(id, owner, area, name, description, createdAt, newLevel, members, rules, subdivisions,
                visiting, extras, color, flags);
    }

    public Claim withRules(PermissionRules newRules) {
        return new Claim(id, owner, area, name, description, createdAt, level, members, newRules, subdivisions,
                visiting, extras, color, flags);
    }

    /** O novo proprietário deixa de ser membro, e o antigo fica sem acesso. */
    public Claim withOwner(UUID newOwner) {
        Claim clean = without(newOwner);
        return new Claim(id, newOwner, area, name, description, createdAt, level, clean.members, clean.rules,
                clean.subdivisions, visiting, extras, color, flags);
    }

    /** O terreno depois de uma venda: sem ninguém de antes, nem as listas e as boas-vindas do antigo dono. */
    public Claim soldTo(UUID newOwner, String newName) {
        VisitRules closed = new VisitRules(VisitRules.Mode.PRIVATE, visiting.category(), null, visiting.entry(), Set.of(),
                Set.of());
        return new Claim(id, newOwner, area, newName, description, createdAt, level, Map.of(), rules.withoutPlayers(),
                subdivisions.stream().map(s -> s.withRules(s.rules().withoutPlayers())).toList(), closed, extras, color, flags);
    }

    public Claim withMember(UUID player, ClaimRole role) {
        Map<UUID, ClaimRole> changed = new HashMap<>(members);
        changed.put(player, role);
        return new Claim(id, owner, area, name, description, createdAt, level, changed, rules, subdivisions,
                visiting, extras, color, flags);
    }

    /** @param enabled {@code null} volta ao padrão do config.yml */
    public Claim withFlag(ClaimFlag flag, @Nullable Boolean enabled) {
        Map<ClaimFlag, Boolean> changed = new HashMap<>(flags);
        if (enabled == null) {
            changed.remove(flag);
        } else {
            changed.put(flag, enabled);
        }
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules, subdivisions, visiting,
                extras, color, changed);
    }

    /** Tira o cargo e todas as regras individuais de um jogador, inclusive nas subdivisões. */
    public Claim without(UUID player) {
        Map<UUID, ClaimRole> changed = new HashMap<>(members);
        changed.remove(player);
        return new Claim(id, owner, area, name, description, createdAt, level, changed, rules.without(player),
                subdivisions.stream().map(s -> s.withRules(s.rules().without(player))).toList(), visiting, extras, color, flags);
    }

    /** Adiciona a subdivisão ou substitui a que tem o mesmo id. */
    public Claim withSubdivision(Subdivision subdivision) {
        List<Subdivision> changed = new ArrayList<>(subdivisions);
        changed.removeIf(s -> s.id() == subdivision.id());
        changed.add(subdivision);
        changed.sort(Comparator.comparingLong(Subdivision::id));
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules, changed, visiting,
                extras, color, flags);
    }

    public Claim withoutSubdivision(long subdivisionId) {
        return new Claim(id, owner, area, name, description, createdAt, level, members, rules,
                subdivisions.stream().filter(s -> s.id() != subdivisionId).toList(), visiting, extras, color, flags);
    }

    public Claim withSubdivision(long subdivisionId, UnaryOperator<Subdivision> change) {
        return subdivision(subdivisionId).map(change).map(this::withSubdivision).orElse(this);
    }
}
