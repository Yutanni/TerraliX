package br.com.terralix.permissions;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Regras de um terreno ou de uma subdivisão. Só guarda o que foi mudado; imutável. */
public record PermissionRules(Map<RuleSubject, Map<ClaimAction, Boolean>> bySubject) {

    public static final PermissionRules NONE = new PermissionRules(Map.of());

    public PermissionRules {
        bySubject = Map.copyOf(bySubject);
    }

    /** Se a ação é permitida para {@code subject}, ou {@code null} se não há regra. */
    public @Nullable Boolean get(RuleSubject subject, ClaimAction action) {
        Map<ClaimAction, Boolean> rules = bySubject.get(subject);
        return rules == null ? null : rules.get(action);
    }

    /** @param allowed {@code null} apaga as regras */
    public PermissionRules with(RuleSubject subject, Collection<ClaimAction> actions, @Nullable Boolean allowed) {
        Map<ClaimAction, Boolean> rules = new EnumMap<>(ClaimAction.class);
        rules.putAll(bySubject.getOrDefault(subject, Map.of()));
        for (ClaimAction action : actions) {
            if (allowed == null) {
                rules.remove(action);
            } else {
                rules.put(action, allowed);
            }
        }
        Map<RuleSubject, Map<ClaimAction, Boolean>> all = new HashMap<>(bySubject);
        if (rules.isEmpty()) {
            all.remove(subject);
        } else {
            all.put(subject, Map.copyOf(rules));
        }
        return new PermissionRules(all);
    }

    public PermissionRules without(UUID player) {
        Map<RuleSubject, Map<ClaimAction, Boolean>> all = new HashMap<>(bySubject);
        return all.remove(new RuleSubject.Player(player)) == null ? this : new PermissionRules(all);
    }

    /** Só as regras dos cargos. */
    public PermissionRules withoutPlayers() {
        Map<RuleSubject, Map<ClaimAction, Boolean>> roles = new HashMap<>(bySubject);
        roles.keySet().removeIf(RuleSubject.Player.class::isInstance);
        return new PermissionRules(roles);
    }

    /** Jogadores que têm alguma regra individual. */
    public Set<UUID> players() {
        return players(rules -> true);
    }

    /** Jogadores que têm alguma permissão dada individualmente. */
    public Set<UUID> allowedPlayers() {
        return players(rules -> rules.containsValue(true));
    }

    private Set<UUID> players(Predicate<Map<ClaimAction, Boolean>> filter) {
        return bySubject.entrySet().stream()
                .filter(entry -> filter.test(entry.getValue()))
                .flatMap(entry -> entry.getKey() instanceof RuleSubject.Player(UUID id) ? Stream.of(id) : Stream.empty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
