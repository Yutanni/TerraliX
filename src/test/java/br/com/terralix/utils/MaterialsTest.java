package br.com.terralix.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.permissions.ActionClassifier;
import br.com.terralix.permissions.ClaimAction;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.junit.jupiter.api.Test;

class MaterialsTest extends PluginTest {

    /** Mudaram de nome na 1.14. */
    private static final Set<String> ONLY_IN_1_13 = Set.of("ROSE_RED", "CACTUS_GREEN", "DANDELION_YELLOW");

    /** A API ainda guarda os nomes de antes da 1.13, com LEGACY_ na frente. */
    @Test
    void osNomesAntigosExistiramMesmo() throws IOException {
        Properties names = new Properties();
        try (InputStream input = Materials.class.getResourceAsStream("/materiais-antigos.properties")) {
            names.load(input);
        }
        names.forEach((now, before) -> {
            assertNotNull(Material.getMaterial(now.toString()), now.toString());
            for (String older : before.toString().split(",")) {
                String name = older.strip().split(":")[0];
                Material legacy = Material.getMaterial("LEGACY_" + name);
                assertTrue(legacy != null || Material.getMaterial(name) != null || ONLY_IN_1_13.contains(name), now + "=" + older);
            }
        });
    }

    @Test
    void itemPeloNome() {
        assertEquals(Material.GOLDEN_SHOVEL, Materials.item("golden_shovel").getType());
        assertNull(Materials.item("NAO_EXISTE"));
        assertNull(Materials.item("POTATOES"));
        assertEquals(Material.OAK_LOG, Materials.ofBlock("minecraft:oak_log[axis=y]"));
    }

    /** Os blocos são achados pelo nome para servir a todas as versões; na de hoje, o jogo diz se faltou algum. */
    @Test
    void aProtecaoConheceTodosOsBlocosDoJogo() {
        Map<Tag<Material>, ClaimAction> expected = Map.ofEntries(
                Map.entry(Tag.DOORS, ClaimAction.DOOR), Map.entry(Tag.TRAPDOORS, ClaimAction.DOOR),
                Map.entry(Tag.FENCE_GATES, ClaimAction.DOOR), Map.entry(Tag.BUTTONS, ClaimAction.REDSTONE),
                Map.entry(Tag.PRESSURE_PLATES, ClaimAction.REDSTONE), Map.entry(Tag.SHULKER_BOXES, ClaimAction.CONTAINER),
                Map.entry(Tag.COPPER_CHESTS, ClaimAction.CONTAINER), Map.entry(Tag.WOODEN_SHELVES, ClaimAction.CONTAINER),
                Map.entry(Tag.BEDS, ClaimAction.MECHANISM), Map.entry(Tag.FLOWER_POTS, ClaimAction.MECHANISM),
                Map.entry(Tag.CANDLES, ClaimAction.MECHANISM), Map.entry(Tag.CANDLE_CAKES, ClaimAction.MECHANISM),
                Map.entry(Tag.ANVIL, ClaimAction.MECHANISM), Map.entry(Tag.CAULDRONS, ClaimAction.MECHANISM));
        expected.forEach((blocks, action) -> blocks.getValues().forEach(type ->
                assertEquals(Optional.of(action), ActionClassifier.clicking(type), type.name())));
        List.of(Material.STONE, Material.OAK_FENCE, Material.BOOKSHELF, Material.OAK_SIGN).forEach(type ->
                assertEquals(Optional.empty(), ActionClassifier.clicking(type), type.name()));
    }
}
