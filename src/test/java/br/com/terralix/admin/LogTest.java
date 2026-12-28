package br.com.terralix.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class LogTest extends PluginTest {

    @Test
    void registraEFiltraOQueMudaNoTerreno() throws Exception {
        PlayerMock ana = player("ana");
        createClaim(ana, 0, 0, 9, 9, "Casa");
        world.getBlockAt(3, 5, 3).setType(Material.OAK_PLANKS);
        cancelled(new BlockBreakEvent(world.getBlockAt(3, 5, 3), ana));

        assertTrue(shown(ana, "terreno logs").contains("quebrou"));
        run(ana, "terreno logs acao:gestao", "criou o terreno");
        run(ana, "terreno logs acao:colocar", "Nada foi registrado");
        run(ana, "terreno logs jogador:ana acao:quebrar tempo:1h raio:20", "ana quebrou");
        assertTrue(say(ana, "terreno logs raio:9999").contains("de 1 a 200"));
        assertTrue(say(ana, "terreno logs acao:voar").contains("Ações: quebrar"));
        assertTrue(say(ana, "terreno logs qualquer coisa").contains("Use /terreno logs"));
        assertEquals(List.of("minecraft:oak_planks"), query("SELECT block_before FROM claim_logs WHERE action = 'BLOCK_BREAK'"));

        PlayerMock bia = player("bia");
        bia.teleport(ana.getLocation());
        assertTrue(say(bia, "terreno logs").contains("não é seu"));
    }

    private String shown(PlayerMock player, String command) throws InterruptedException {
        received(player);
        player.performCommand(command);
        return String.join("\n", receivedUntil(player, "quebrou"));
    }
}
