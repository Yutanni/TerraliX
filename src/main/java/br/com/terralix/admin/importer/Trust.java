package br.com.terralix.admin.importer;

import br.com.terralix.permissions.ClaimAction;
import java.util.EnumSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** O que o GriefPrevention deixa alguém fazer em um terreno, do menor para o maior. */
enum Trust {

    ACCESS(EnumSet.of(ClaimAction.DOOR, ClaimAction.REDSTONE)),
    CONTAINERS(EnumSet.of(ClaimAction.DOOR, ClaimAction.REDSTONE, ClaimAction.CONTAINER, ClaimAction.FURNACE,
            ClaimAction.ANIMAL, ClaimAction.HARVEST)),
    BUILD(EnumSet.allOf(ClaimAction.class));

    private final Set<ClaimAction> actions;

    Trust(Set<ClaimAction> actions) {
        this.actions = actions;
    }

    static Trust greater(Trust one, @Nullable Trust other) {
        return other != null && other.compareTo(one) > 0 ? other : one;
    }

    boolean allows(ClaimAction action) {
        return actions.contains(action);
    }
}
