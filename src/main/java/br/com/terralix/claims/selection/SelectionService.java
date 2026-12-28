package br.com.terralix.claims.selection;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Criação em andamento de cada jogador: o primeiro canto e o que ele vai criar, um terreno ou um
 * subterreno. Só na memória.
 */
public final class SelectionService {

    /** Um subterreno que já tem nome e espera os dois cantos. */
    record SubdivisionDraft(long claim, String name) {
    }

    private final Map<UUID, Selection> corners = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, SubdivisionDraft> subdivisions = new HashMap<>();

    void start(UUID player, Selection corner) {
        corners.put(player, corner);
    }

    @Nullable Selection corner(UUID player) {
        return corners.get(player);
    }

    /** Esquece o canto, mas não o nome. @return se havia um canto marcado */
    boolean clearCorner(UUID player) {
        return corners.remove(player) != null;
    }

    /** Guarda o nome do próximo terreno que o jogador criar. */
    public void chooseName(UUID player, String name) {
        clear(player);
        names.put(player, name);
    }

    /** Os próximos dois cantos passam a criar um subterreno. */
    public void startSubdivision(UUID player, long claim, String name) {
        clear(player);
        subdivisions.put(player, new SubdivisionDraft(claim, name));
    }

    @Nullable SubdivisionDraft subdivision(UUID player) {
        return subdivisions.get(player);
    }

    @Nullable String chosenName(UUID player) {
        return names.get(player);
    }

    /** Esquece o canto e o que ia ser criado. @return se havia algo */
    public boolean clear(UUID player) {
        boolean named = names.remove(player) != null | subdivisions.remove(player) != null;
        return clearCorner(player) || named;
    }

    public void clearAll() {
        corners.clear();
        names.clear();
        subdivisions.clear();
    }
}
