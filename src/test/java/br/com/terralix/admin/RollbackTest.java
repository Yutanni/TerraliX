package br.com.terralix.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class RollbackTest extends PluginTest {

    private PlayerMock ana;
    private PlayerMock chefe;

    @BeforeEach
    void prepare() throws Exception {
        ana = player("ana");
        chefe = player("chefe");
        chefe.setOp(true);
        createClaim(ana, 0, 0, 19, 19, "Vila Nova");
        chefe.teleport(ana.getLocation());
        received(chefe);
    }

    private Block breakBlock(int x, Material type) {
        Block block = world.getBlockAt(x, 5, 3);
        block.setType(type);
        cancelled(new BlockBreakEvent(block, ana));
        block.setType(Material.AIR);
        return block;
    }

    private void place(Block block, Material type) {
        BlockState before = block.getState();
        block.setType(type);
        cancelled(new BlockPlaceEvent(block, before, block.getRelative(BlockFace.DOWN), new ItemStack(type), ana, true,
                EquipmentSlot.HAND));
    }

    @Test
    void desfazERefaz() throws Exception {
        Block broken = breakBlock(3, Material.OAK_PLANKS);
        Block placed = world.getBlockAt(4, 5, 3);
        place(placed, Material.TNT);
        // Um bloco mudado duas vezes volta para o que era antes de tudo.
        Block both = breakBlock(5, Material.STONE);
        place(both, Material.DIRT);

        assertTrue(say(chefe, "terreno admin rollback").contains("Use /terreno admin rollback"));
        assertTrue(say(chefe, "terreno admin rollback confirmar").contains("Não há nada"));
        run(chefe, "terreno admin rollback jogador:ana tempo:1h", "É assim que 3 bloco(s)");
        assertEquals(Material.AIR, broken.getType());
        assertTrue(say(chefe, "terreno admin rollback cancelar").contains("Nada mudou"));

        run(chefe, "terreno admin rollback jogador:ana tempo:1h", "É assim que 3 bloco(s)");
        run(chefe, "terreno admin rollback confirmar", "3 bloco(s) voltaram");
        assertEquals(Material.OAK_PLANKS, broken.getType());
        assertEquals(Material.AIR, placed.getType());
        assertEquals(Material.STONE, both.getType());
        assertEquals(List.of(chefe.getName() + " 3 AIR OAK_PLANKS", chefe.getName() + " 4 TNT AIR",
                chefe.getName() + " 5 DIRT STONE"), ((TestPlugin) plugin).history);
        run(chefe, "terreno admin rollback jogador:ana tempo:1h", "Não há blocos");

        run(chefe, "terreno admin rollback desfazer", "ficaram como antes");
        assertEquals(Material.AIR, broken.getType());
        assertEquals(Material.TNT, placed.getType());
        assertEquals(Material.DIRT, both.getType());
        assertTrue(say(chefe, "terreno admin rollback desfazer").contains("não fez nenhum"));
        run(chefe, "terreno admin rollback jogador:ana tempo:1h", "É assim que 3 bloco(s)");
    }

    @Test
    void naoMexeNoQueMudouDepoisNemEmBausComItens() throws Exception {
        Block rebuilt = breakBlock(3, Material.OAK_PLANKS);
        Block chest = world.getBlockAt(4, 5, 3);
        place(chest, Material.CHEST);
        rebuilt.setType(Material.GLASS);
        ((Chest) chest.getState(false)).getInventory().addItem(new ItemStack(Material.DIAMOND));

        run(chefe, "terreno admin rollback tempo:1h", "É assim que 2 bloco(s)");
        run(chefe, "terreno admin rollback confirmar", "0 bloco(s) voltaram. 2 ficaram");
        assertEquals(Material.GLASS, rebuilt.getType());
        assertEquals(Material.CHEST, chest.getType());
    }

    @Test
    void respeitaOsFiltrosEOLimite() throws Exception {
        breakBlock(3, Material.OAK_PLANKS);
        breakBlock(15, Material.OAK_PLANKS);
        run(chefe, "terreno admin rollback tempo:1h raio:5", "É assim que 1 bloco(s)");
        run(chefe, "terreno admin rollback tempo:1h acao:colocar", "Não há blocos");
        run(chefe, "terreno admin rollback tempo:1h acao:bau", "Não há blocos");
        configure("registros.rollback.maximo-de-blocos", 1);
        run(chefe, "terreno admin rollback tempo:1h", "São mais de 1");
    }
}
