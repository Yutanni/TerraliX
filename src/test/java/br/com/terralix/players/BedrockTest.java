package br.com.terralix.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class BedrockTest extends PluginTest {

    /** Anota os blocos que só mudam na tela, que o servidor simulado não guarda. */
    private static final class TouchPlayer extends PlayerMock {

        private final List<Material> shown = new ArrayList<>();

        TouchPlayer(ServerMock server, String name, UUID id) {
            super(server, name, id);
        }

        @Override
        public void sendBlockChange(Location at, BlockData block) {
            shown.add(block.getMaterial());
        }
    }

    private TouchPlayer touchPlayer() throws InterruptedException {
        TouchPlayer player = new TouchPlayer(server, ".celular", new UUID(0, 2535400000000000L));
        server.addPlayer(player);
        settle();
        received(player);
        return player;
    }

    @Test
    void botoesDoChatMostramOComando() throws Exception {
        TouchPlayer touch = touchPlayer();
        PlayerMock java = player("java");
        assertTrue(BedrockPlayers.isBedrock(touch.getUniqueId()));
        assertFalse(BedrockPlayers.isBedrock(java.getUniqueId()));

        createClaim(java, 100, 100, 109, 109, "Casa");
        createClaim(touch, 0, 0, 9, 9, "Barco");
        String text = say(touch, "terreno deletar");
        assertTrue(text.contains("(/terreno deletar confirmar)"), text);
        assertFalse(say(java, "terreno deletar").contains("(/terreno"));
        touch.performCommand("terreno cofre");
        String vault = String.join("\n", receivedUntil(touch, "Depositar"));
        assertTrue(vault.contains("[Depositar] (/terreno cofre depositar ...)"), vault);
        // A ajuda já mostra cada comando.
        assertFalse(say(touch, "terreno ajuda").contains("(/terreno info"));
    }

    @Test
    void limitesSaoBlocosNaTela() throws Exception {
        world.loadChunk(0, 0);
        TouchPlayer touch = touchPlayer();
        createClaim(touch, 0, 0, 9, 9, "Barco");
        touch.shown.clear();
        say(touch, "terreno mapa");
        // Os blocos saem no tick seguinte, senão o servidor os desfaz ao responder ao clique.
        server.getScheduler().performOneTick();
        assertTrue(touch.shown.contains(Material.GLOWSTONE), touch.shown.toString());
        assertEquals(0, world.getEntitiesByClass(BlockDisplay.class).size());
        touch.shown.clear();
        server.getScheduler().performTicks(20L * 60);
        // Cada bloco volta a ser o que é no mundo.
        assertEquals(12, touch.shown.size());
        assertFalse(touch.shown.contains(Material.GLOWSTONE));
    }
}
