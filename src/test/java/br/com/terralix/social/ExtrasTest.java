package br.com.terralix.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class ExtrasTest extends PluginTest {

    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void prepare() throws Exception {
        ana = player("ana");
        bia = player("bia");
        createClaim(ana, 0, 0, 19, 19, "Vila Nova");
        // Portais, cores e anúncios dependem do nível.
        execute("UPDATE claims SET level = 4");
        plugin.reload();
        settle();
        bia.teleport(new Location(world, 100, 5, 100));
        received(bia);
    }

    private void walk(PlayerMock player, double x, double z) {
        PlayerMoveEvent event = new PlayerMoveEvent(player, player.getLocation(), new Location(world, x, 5, z));
        server.getPluginManager().callEvent(event);
        if (!event.isCancelled()) {
            player.setLocation(event.getTo());
        }
    }

    private void write(PlayerMock player, Block block, String... lines) throws InterruptedException {
        block.setType(Material.OAK_SIGN);
        List<Component> text = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            text.add(Component.text(i < lines.length ? lines[i] : ""));
        }
        server.getPluginManager().callEvent(new SignChangeEvent(block, player, text, Side.FRONT));
        settle();
    }

    private static String line(Block block, int line) {
        return PlainTextComponentSerializer.plainText()
                .serialize(((Sign) block.getState()).getSide(Side.FRONT).line(line));
    }

    @Test
    void portalLevaAoOutroTerreno() throws Exception {
        PlayerMock caio = player("caio");
        createClaim(caio, 60, 60, 79, 79, "Porto");
        run(caio, "terreno acesso publico", "Visitas a Porto");
        ana.teleport(new Location(world, 5, 5, 5));
        assertTrue(say(ana, "terreno portal criar Vila Nova").contains("Escolha outro"));
        run(ana, "terreno portal criar Porto", "Portal para Porto criado");
        assertTrue(say(ana, "terreno portal criar Porto").contains("Já existe um portal"));
        assertTrue(say(ana, "terreno portal listar").contains("Porto em 5, 5, 5"));

        plugin.reload();
        settle();
        ana.setOp(true);
        ana.setLocation(new Location(world, 6, 5, 5));
        received(ana);
        walk(ana, 5, 5);
        receivedUntil(ana, "Você chegou em Porto");
        ana.teleport(new Location(world, 5, 5, 5));
        run(ana, "terreno portal remover", "foi removido");
        assertTrue(say(ana, "terreno portal").contains("não tem portais"));
        assertTrue(say(bia, "terreno portal").contains("não está dentro"));
    }

    @Test
    void noPortalSoCancelaQuemSaiDele() throws Exception {
        PlayerMock caio = player("caio");
        createClaim(caio, 60, 60, 79, 79, "Porto");
        run(caio, "terreno acesso publico", "Visitas a Porto");
        ana.teleport(new Location(world, 5, 5, 5));
        run(ana, "terreno portal criar Porto", "Portal para Porto criado");

        ana.setLocation(new Location(world, 6, 5, 5));
        walk(ana, 5, 5);
        receivedUntil(ana, "Fique parado");
        ana.setLocation(new Location(world, 7, 5, 5));
        receivedUntil(ana, "você se mexeu");

        walk(ana, 5, 5);
        receivedUntil(ana, "Fique parado");
        ana.setLocation(new Location(world, 5.9, 5, 5.9));
        receivedUntil(ana, "Você chegou em Porto");
    }

    @Test
    void portalRespeitaOLimite() throws Exception {
        configure("portais.por-terreno", 0);
        createClaim(ana, 60, 60, 79, 79, "Porto");
        ana.teleport(new Location(world, 5, 5, 5));
        assertTrue(say(ana, "terreno portal criar Porto").contains("até 0 portais"));
    }

    @Test
    void corEEstatisticas() throws Exception {
        assertTrue(say(ana, "terreno cor").contains("azul-claro"));
        assertTrue(say(ana, "terreno cor invisivel").contains("Cores:"));
        run(ana, "terreno cor roxo", "agora são da cor roxo");
        assertEquals(List.of("roxo"), query("SELECT color FROM claims"));
        run(ana, "terreno cor nenhuma", "voltaram à cor comum");
        run(ana, "terreno estatisticas", "Área: 400 de");
    }

    @Test
    void mapaDeExploracao() {
        List<String> lines = List.of(say(ana, "terreno explorar").split("\n"));
        assertEquals(15, lines.size());
        assertEquals(33, lines.get(1).length());
        assertTrue(lines.get(7).contains("█"));
        assertFalse(lines.get(1).contains("█"));
    }

    @Test
    void anunciaSoOQueEstaAberto() throws Exception {
        assertTrue(say(ana, "terreno anunciar").contains("Só terrenos públicos"));
        run(ana, "terreno acesso publico", "Visitas a Vila Nova");
        assertTrue(say(ana, "terreno anunciar confirmar").contains("Não há nada"));
        assertTrue(say(ana, "terreno anunciar").contains("Isto custa $500"));
        ((TestPlugin) plugin).economy.set(ana.getUniqueId(), 1200);
        assertTrue(say(ana, "terreno anunciar").contains("[Anunciar]"));
        run(ana, "terreno anunciar confirmar", "Conheça Vila Nova");
        receivedUntil(bia, "Conheça Vila Nova");
        assertTrue(say(ana, "terreno anunciar").contains("Espere"));
        assertEquals(700, ((TestPlugin) plugin).economy.balance(ana.getUniqueId()));
    }

    @Test
    void placaDeVisitaLevaAoTerreno() throws Exception {
        run(ana, "terreno acesso publico", "Visitas a Vila Nova");
        Block sign = world.getBlockAt(100, 5, 101);
        write(bia, sign, "[Visitar]", "Vila Nova");
        receivedUntil(bia, "Placa pronta");
        assertEquals("Vila Nova", line(sign, 1));
        assertEquals("ana", line(sign, 2));

        bia.setOp(true);
        received(bia);
        assertEquals(Event.Result.DENY, click(bia, Action.RIGHT_CLICK_BLOCK, sign).useInteractedBlock());
        receivedUntil(bia, "Você chegou em Vila Nova");
    }

    @Test
    void placaDoTerrenoSoDeQuemCuidaDele() throws Exception {
        Block sign = world.getBlockAt(3, 5, 3);
        write(bia, sign, "[terreno]");
        // A proteção não deixa quem é de fora escrever ali.
        assertEquals("", line(sign, 1));
        write(ana, sign, "[terreno]");
        assertEquals("Vila Nova", line(sign, 1));
        // Um clique mostra os dados até para quem é de fora.
        received(bia);
        click(bia, Action.RIGHT_CLICK_BLOCK, sign);
        assertTrue(String.join("\n", received(bia)).contains("Vila Nova"));
    }

    @Test
    void placaSemTerrenoNaoFica() throws Exception {
        write(bia, world.getBlockAt(100, 5, 101), "[Visitar]", "Atlântida");
        assertTrue(String.join("\n", received(bia)).contains("Não encontrei"));
    }
}
