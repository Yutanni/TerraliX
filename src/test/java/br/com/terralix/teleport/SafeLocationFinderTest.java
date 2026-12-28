package br.com.terralix.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import java.util.Optional;
import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class SafeLocationFinderTest extends PluginTest {

    private final SafeLocationFinder finder = new SafeLocationFinder(new FakeWorldAccess());

    /** O mundo simulado tem grama até a altura 4. */
    private Location at(double y) {
        return new Location(world, 0.5, y, 0.5, 90, 10);
    }

    @Test
    void ficaNoMesmoLugarSeForSeguro() {
        assertEquals(Optional.of(at(5)), finder.find(at(5), 3));
    }

    @Test
    void procuraOChaoEMantemOOlhar() {
        assertEquals(Optional.of(at(5)), finder.find(at(7), 3));
        assertEquals(Optional.of(at(5)), finder.find(at(3), 3));
        assertTrue(finder.find(at(20), 3).isEmpty());
    }

    @Test
    void desviaDePerigosETetosBaixos() {
        for (Material danger : List.of(Material.LAVA, Material.CACTUS, Material.FIRE, Material.MAGMA_BLOCK)) {
            world.getBlockAt(0, danger == Material.FIRE ? 5 : 4, 0).setType(danger);
            assertFalse(finder.isSafe(at(5)), danger.name());
            Location found = finder.find(at(5), 3).orElseThrow();
            assertTrue(found.getBlockX() != 0 || found.getBlockZ() != 0, danger.name());
            world.getBlockAt(0, 5, 0).setType(Material.AIR);
            world.getBlockAt(0, 4, 0).setType(Material.GRASS_BLOCK);
        }
        world.getBlockAt(0, 6, 0).setType(Material.STONE);
        assertFalse(finder.isSafe(at(5)));
        world.getBlockAt(0, 6, 0).setType(Material.WATER);
        assertFalse(finder.isSafe(at(5)));
    }

    @Test
    void naoSaiDaBordaDoMundo() {
        world.getWorldBorder().setSize(10);
        assertTrue(finder.isSafe(at(5)));
        assertFalse(finder.isSafe(new Location(world, 40.5, 5, 0.5)));
    }
}
