package br.com.terralix.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.utils.Actors;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Terreno de {@code owner} de 0, 0 a 9, 9. O bloco 10, 5 fica logo do lado de fora. */
class ProtectionTest extends PluginTest {

    private PlayerMock owner;
    private PlayerMock visitor;

    @BeforeEach
    void createClaim() throws Exception {
        owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
        visitor = server.addPlayer();
    }

    @Test
    void soODonoQuebraEConstroi() {
        while (visitor.nextActionBar() != null) {
            // O nome do terreno em que ele entrou.
        }
        assertTrue(cancelled(new BlockBreakEvent(block(5, 5), visitor)));
        assertEquals("Você não tem permissão no terreno Casa.",
                PlainTextComponentSerializer.plainText().serialize(visitor.nextActionBar()));
        assertFalse(cancelled(new BlockBreakEvent(block(5, 5), owner)));
        assertFalse(cancelled(new BlockBreakEvent(block(10, 5), visitor)));

        assertTrue(cancelled(place(visitor, block(9, 5), block(10, 5))));
        assertFalse(cancelled(place(visitor, block(10, 5), block(11, 5))));
        assertFalse(cancelled(place(owner, block(9, 5), block(10, 5))));
        assertTrue(cancelled(new PlayerBucketEmptyEvent(visitor, block(9, 5), block(10, 5), BlockFace.WEST,
                Material.WATER_BUCKET, new ItemStack(Material.BUCKET), EquipmentSlot.HAND)));
    }

    @ParameterizedTest
    @EnumSource(value = Material.class, names = {"CHEST", "BARREL", "FURNACE", "OAK_DOOR", "OAK_TRAPDOOR", "LEVER",
        "STONE_BUTTON", "REPEATER", "SWEET_BERRY_BUSH", "ANVIL", "RED_BED", "WHITE_SHULKER_BOX", "FLOWER_POT",
        "COPPER_CHEST", "OAK_SHELF", "STONE"})
    void visitanteNaoUsaBlocos(Material material) {
        block(5, 5).setType(material);

        assertEquals(Event.Result.DENY, click(visitor, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        assertEquals(Event.Result.ALLOW, click(owner, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
    }

    @Test
    void visitanteAindaUsaOQueESoDele() {
        block(5, 5).setType(Material.CRAFTING_TABLE);
        assertEquals(Event.Result.ALLOW, click(visitor, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());

        block(5, 5).setType(Material.STONE);
        assertEquals(Event.Result.DEFAULT, use(visitor, Material.BREAD, block(5, 5)));
        assertEquals(Event.Result.DEFAULT, use(visitor, Material.BOW, block(5, 5)));
        assertEquals(Event.Result.DENY, use(visitor, Material.BONE_MEAL, block(5, 5)));
        assertEquals(Event.Result.DENY, use(visitor, Material.FLINT_AND_STEEL, block(5, 5)));
        // De fora, mirando a face que dá para dentro do terreno.
        PlayerInteractEvent outside = new PlayerInteractEvent(visitor, Action.RIGHT_CLICK_BLOCK,
                new ItemStack(Material.COW_SPAWN_EGG), block(10, 5), BlockFace.WEST, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(outside);
        assertEquals(Event.Result.DENY, outside.useItemInHand());
    }

    @Test
    void visitanteNaoPisaNaPlantacaoNemNaPlaca() {
        block(5, 5).setType(Material.FARMLAND);
        assertEquals(Event.Result.DENY, click(visitor, Action.PHYSICAL, block(5, 5)).useInteractedBlock());
        block(5, 5).setType(Material.STONE_PRESSURE_PLATE);
        assertEquals(Event.Result.DENY, click(visitor, Action.PHYSICAL, block(5, 5)).useInteractedBlock());
        assertEquals(Event.Result.ALLOW, click(owner, Action.PHYSICAL, block(5, 5)).useInteractedBlock());
    }

    @Test
    void animaisSaoProtegidosEMonstrosNao() {
        Cow cow = world.spawn(block(5, 5).getLocation(), Cow.class);
        Arrow arrow = world.spawn(block(12, 5).getLocation(), Arrow.class);
        arrow.setShooter(visitor);

        assertTrue(cancelled(new PlayerInteractEntityEvent(visitor, cow)));
        assertFalse(cancelled(new PlayerInteractEntityEvent(owner, cow)));
        assertEquals(visitor, Actors.responsible(arrow));
        assertTrue(Actors.isProtected(cow));
        assertFalse(Actors.isProtected(world.spawn(block(5, 5).getLocation(), Zombie.class)));

        Wolf pet = world.spawn(block(5, 5).getLocation(), Wolf.class);
        pet.setOwner(visitor);
        assertFalse(cancelled(new PlayerInteractEntityEvent(visitor, pet)));
        assertEquals(visitor, Actors.responsible(pet));
    }

    @Test
    void liquidosEPistoesParamNaDivisa() throws Exception {
        assertTrue(cancelled(new BlockFromToEvent(block(10, 5), block(9, 5))));
        assertFalse(cancelled(new BlockFromToEvent(block(9, 5), block(10, 5))));
        assertFalse(cancelled(new BlockFromToEvent(block(4, 5), block(5, 5))));

        assertTrue(cancelled(new BlockPistonExtendEvent(block(10, 5), List.of(), BlockFace.WEST)));
        assertTrue(cancelled(new BlockPistonExtendEvent(block(12, 5), List.of(block(11, 5), block(10, 5)),
                BlockFace.WEST)));
        assertFalse(cancelled(new BlockPistonExtendEvent(block(9, 5), List.of(), BlockFace.EAST)));

        // Dois terrenos do mesmo dono funcionam como um só.
        createClaim(owner, 10, 0, 19, 9, "Anexo");
        assertFalse(cancelled(new BlockFromToEvent(block(10, 5), block(9, 5))));
    }

    @Test
    void opcoesDesligamCadaProtecaoDoAmbiente() throws Exception {
        replace("config.yml", "  liquidos: true", "  liquidos: false");
        plugin.reload();

        assertFalse(cancelled(new BlockFromToEvent(block(10, 5), block(9, 5))));
        assertTrue(cancelled(new BlockBreakEvent(block(5, 5), visitor)));
    }

    @Test
    void bypassLiberaEDeixaDeValerQuandoAPessoaSai() {
        PlayerMock admin = admin();
        assertTrue(cancelled(new BlockBreakEvent(block(5, 5), admin)));
        admin.performCommand("terreno admin bypass");
        assertFalse(cancelled(new BlockBreakEvent(block(5, 5), admin)));
        admin.setOp(false);
        assertTrue(cancelled(new BlockBreakEvent(block(5, 5), admin)));
        admin.setOp(true);
        admin.disconnect();
        admin.reconnect();
        assertTrue(cancelled(new BlockBreakEvent(block(5, 5), admin)));
    }

    private BlockPlaceEvent place(PlayerMock player, Block block, Block against) {
        return new BlockPlaceEvent(block, block.getState(), against, new ItemStack(Material.STONE), player, true,
                EquipmentSlot.HAND);
    }

    private Event.Result use(PlayerMock player, Material item, Block block) {
        player.getInventory().setItemInMainHand(new ItemStack(item));
        return click(player, Action.RIGHT_CLICK_BLOCK, block).useItemInHand();
    }
}
