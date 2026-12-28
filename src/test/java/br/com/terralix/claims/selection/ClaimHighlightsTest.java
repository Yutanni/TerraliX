package br.com.terralix.claims.selection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.selection.ClaimHighlights.Point;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

/** O que aparece para cada jogador é verificado no servidor de verdade: o simulado não tem essa parte. */
class ClaimHighlightsTest extends PluginTest {

    private static final UUID WORLD = new UUID(0, 1);

    @Test
    void marcaCantosVizinhosELadosCompridos() {
        Map<Point, Boolean> small = ClaimHighlights.markers(ClaimArea.between(WORLD, 0, 0, 8, 10), 4, 5, 48);
        assertEquals(12, small.size());
        assertEquals(4, small.values().stream().filter(corner -> corner).count());
        assertTrue(small.get(new Point(8, 10)));
        assertFalse(small.get(new Point(7, 10)));
        assertFalse(small.get(new Point(8, 9)));

        Map<Point, Boolean> wide = ClaimHighlights.markers(ClaimArea.between(WORLD, 0, 0, 30, 4), 15, 2, 48);
        assertEquals(12 + 2 * 2, wide.size());
        assertTrue(wide.containsKey(new Point(20, 4)));
        assertEquals(1, ClaimHighlights.markers(ClaimArea.between(WORLD, 3, 3, 3, 3), 0, 0, 48).size());
    }

    @Test
    void marcaSoOQueEstaPerto() {
        ClaimArea large = ClaimArea.between(WORLD, 0, 0, 100_000, 100_000);

        assertEquals(Set.of(new Point(490, 0), new Point(500, 0), new Point(510, 0)),
                ClaimHighlights.markers(large, 500, 0, 10).keySet());
        assertTrue(ClaimHighlights.markers(large, 5_000, 5_000, 48).isEmpty());
    }

    @Test
    void achaOChaoAcimaEAbaixo() {
        block(3, 3).getRelative(0, 5, 0).setType(Material.STONE);
        int surface = ClaimHighlights.ground(world, 0, 40, 0).getY();

        assertTrue(world.getBlockAt(0, surface, 0).isSolid());
        assertFalse(world.getBlockAt(0, surface + 1, 0).isSolid());
        assertEquals(surface, ClaimHighlights.ground(world, 0, world.getMinHeight(), 0).getY());
    }
}
