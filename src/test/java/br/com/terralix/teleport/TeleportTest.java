package br.com.terralix.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class TeleportTest extends PluginTest {

    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void players() throws Exception {
        configure("teleporte.espera-segundos", 0);
        configure("teleporte.intervalo-segundos.tpa", 0);
        ana = player("Ana");
        bia = player("Bia");
        ana.teleport(new Location(world, 0.5, 5, 0.5));
        bia.teleport(new Location(world, 100.5, 5, 100.5));
    }

    private static boolean near(PlayerMock player, double x, double z) {
        return Math.abs(player.getLocation().getX() - x) < 2 && Math.abs(player.getLocation().getZ() - z) < 2;
    }

    @Test
    void tpaLevaQuemPediuETpahereTrazOOutro() throws Exception {
        assertTrue(say(ana, "tpa Bia").contains("Pedido enviado para Bia"));
        assertTrue(String.join("\n", received(bia)).contains("Ana quer ir até você"));
        assertTrue(say(ana, "tpa Bia").contains("já tem um pedido"));
        say(bia, "tpaccept");
        settle();
        assertTrue(near(ana, 100, 100));

        ana.teleport(new Location(world, 0.5, 5, 0.5));
        say(ana, "tpahere Bia");
        say(bia, "tpaccept Ana");
        settle();
        assertTrue(near(bia, 0, 0));
        assertEquals(List.of("TO_TARGET ACCEPTED", "TO_REQUESTER ACCEPTED"),
                query("SELECT type || ' ' || outcome FROM teleport_requests ORDER BY id"));
    }

    @Test
    void recusarCancelarEExpirarEncerramOPedido() throws Exception {
        say(ana, "tpa Bia");
        assertTrue(say(bia, "tpdeny").contains("recusou o pedido de Ana"));
        assertTrue(say(bia, "tpaccept").contains("não tem pedidos"));
        say(ana, "tpa Bia");
        assertTrue(say(ana, "tpcancel").contains("cancelados"));
        assertTrue(say(ana, "tpcancel").contains("nada para cancelar"));
        say(ana, "tpa Bia");
        bia.disconnect();
        settle();
        assertEquals(List.of("DENIED", "CANCELLED", "CANCELLED"),
                query("SELECT outcome FROM teleport_requests ORDER BY id"));
        assertTrue(say(ana, "tpa Bia").contains("não está no servidor"));
        assertTrue(say(ana, "tpa Ana").contains("outra pessoa"));
    }

    @Test
    void bloquearEDesligarImpedemPedidosEFicamGravados() throws Exception {
        run(bia, "tpblock Ana", "não pode mais mandar pedidos");
        assertTrue(say(ana, "tpa Bia").contains("não está recebendo"));
        assertTrue(say(ana, "tpahere Bia").contains("não está recebendo"));
        plugin.reload();
        settle();
        assertTrue(say(ana, "tpa Bia").contains("não está recebendo"));
        run(bia, "tpblock Ana", "foi desbloqueado");
        run(bia, "tptoggle", "não recebe mais");
        assertTrue(say(ana, "tpa Bia").contains("não está recebendo"));
        run(bia, "tptoggle", "voltou a receber");
        assertTrue(say(ana, "tpa Bia").contains("Pedido enviado"));
    }

    @Test
    void andarELevarDanoCancelamAEspera() throws Exception {
        configure("teleporte.espera-segundos", 3);
        ana.performCommand("sethome casa");
        receivedUntil(ana, "criada");
        ana.teleport(new Location(world, 30.5, 5, 30.5));

        assertTrue(say(ana, "home casa").contains("Você vai em 3 s"));
        ana.setLocation(new Location(world, 31.5, 5, 30.5));
        receivedUntil(ana, "porque você se mexeu");

        say(ana, "home casa");
        ana.simulateDamage(1, (Entity) null);
        assertTrue(String.join("\n", received(ana)).contains("levou dano"));
        server.getScheduler().performTicks(80);
        settle();
        assertTrue(near(ana, 31, 30));

        say(ana, "home casa");
        // Olhar em volta não cancela.
        Location looking = ana.getLocation();
        looking.setYaw(170);
        ana.setLocation(looking);
        server.getScheduler().performTicks(80);
        receivedUntil(ana, "Você chegou em casa");
        assertTrue(near(ana, 0, 0));
    }

    @Test
    void quemLutouEspera() throws Exception {
        run(ana, "sethome casa", "criada");
        bia.teleport(ana.getLocation());
        ana.simulateDamage(1, bia);
        assertTrue(say(ana, "home casa").contains("acabou de lutar"));
        assertTrue(say(bia, "back").contains("acabou de lutar"));
    }

    @Test
    void intervaloSoComecaDepoisDaChegada() throws Exception {
        run(ana, "sethome casa", "criada");
        run(ana, "home casa", "Você chegou");
        assertTrue(say(ana, "home casa").contains("Espere"));
        ana.setOp(true);
        run(ana, "home casa", "Você chegou");
    }

    @Test
    void backVoltaDoTeleporteEDaMorte() throws Exception {
        configure("teleporte.intervalo-segundos.back", 0);
        assertTrue(say(ana, "back").contains("Não há um lugar"));
        run(ana, "sethome casa", "criada");
        ana.teleport(new Location(world, 60.5, 5, 60.5));
        settle();
        run(ana, "home casa", "Você chegou");
        run(ana, "back", "voltou para onde estava");
        assertTrue(near(ana, 60, 60));
        run(ana, "back", "voltou para onde estava");
        assertTrue(near(ana, 0, 0));

        ana.disconnect();
        settle();
        ana.reconnect();
        settle();
        received(ana);
        run(ana, "back", "voltou para onde estava");
        assertTrue(near(ana, 60, 60));
    }

    @Test
    void mundoBloqueadoETerrenoFechadoRecusam() throws Exception {
        PlayerMock owner = player("Dono");
        createClaim(owner, 0, 0, 9, 9, "Casa");
        assertTrue(say(ana, "sethome casa").contains("não pode criar uma home no terreno Casa"));
        // O dono recebe quem ele aceitar.
        say(bia, "tpa Dono");
        say(owner, "tpaccept");
        settle();
        assertTrue(near(bia, 0, 0));
        // Ana está no terreno, mas não faz parte dele, então não pode receber ninguém.
        bia.teleport(new Location(world, 100.5, 5, 100.5));
        say(bia, "tpa Ana");
        received(bia);
        say(ana, "tpaccept");
        receivedUntil(bia, "está fechado para você");

        configure("teleporte.mundos-bloqueados", List.of("world"));
        assertTrue(say(bia, "back").contains("neste mundo"));
        assertTrue(say(owner, "sethome x").contains("neste mundo"));
    }
}
