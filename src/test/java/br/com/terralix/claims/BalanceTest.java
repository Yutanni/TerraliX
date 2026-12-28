package br.com.terralix.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** O extrato de blocos e o tutorial. */
class BalanceTest extends PluginTest {

    private PlayerMock owner;

    @BeforeEach
    void createClaim() throws Exception {
        owner = player("dona");
        createClaim(owner, 0, 0, 9, 9, "Casa");
    }

    private void play(PlayerMock player, int minutes) throws InterruptedException {
        for (int i = 0; i < minutes; i++) {
            player.teleport(player.getLocation().add(i % 2 == 0 ? 1 : -1, 0, 0));
            server.getScheduler().performTicks(1200);
        }
        settle();
    }

    @Test
    void extratoSomaCadaOrigem() throws Exception {
        String empty = say(owner, "terreno saldo");
        assertTrue(empty.contains("100 de 3.000 em uso, em 1 terreno(s)"), empty);
        assertTrue(empty.contains("Para começar: 3.000"), empty);
        assertTrue(empty.contains("mais 500 por hora, até 30.000"), empty);
        assertFalse(empty.contains("Comprados"), empty);
        assertTrue(empty.contains("Livres: 2.900. Dá para um terreno de 53×53"), empty);

        ((TestPlugin) plugin).economy.set(owner.getUniqueId(), 5000);
        say(owner, "terreno comprar blocos");
        run(owner, "terreno comprar confirmar", "blocos no seu saldo");
        PlayerMock admin = admin();
        settle();
        run(admin, "terreno admin saldo dona 250", "dona recebeu 250 blocos e agora tem 4.250");
        receivedUntil(owner, "deu 250 blocos a você");
        run(admin, "terreno admin saldo dona -50", "dona perdeu 50 blocos e agora tem 4.200");
        String full = say(owner, "terreno saldo");
        assertTrue(full.contains("100 de 4.200"), full);
        assertTrue(full.contains("Comprados: 1.000"), full);
        assertTrue(full.contains("Recebidos: 200"), full);
        assertEquals(1000, ((TestPlugin) plugin).economy.balance(owner.getUniqueId()));
        assertTrue(say(admin, "terreno admin saldo dona").contains("Blocos de dona"));

        plugin.reload();
        assertTrue(say(owner, "terreno saldo").contains("100 de 4.200"));
        assertEquals(List.of("BLOCKS_BOUGHT", "BLOCKS_GRANTED", "BLOCKS_GRANTED"),
                query("SELECT action FROM claim_logs WHERE action LIKE 'BLOCKS%' ORDER BY action"));
    }

    @Test
    void jogarDaBlocosEFicarParadoNao() throws Exception {
        play(owner, 13);
        long earned = Long.parseLong(query("SELECT CAST(played AS INTEGER) FROM block_balances").getFirst());
        assertTrue(earned > 0, "salvou " + earned);
        plugin.reload();
        String played = say(owner, "terreno saldo");
        assertTrue(played.contains("Jogando: 1") || played.contains("Jogando: 9"), played);
        server.getScheduler().performTicks(1200L * 60);
        settle();
        assertEquals(played, say(owner, "terreno saldo"));
    }

    @Test
    void passarDoSaldoNaoTiraNada() throws Exception {
        configure("saldo.inicial", 60);
        String over = say(owner, "terreno saldo");
        assertTrue(over.contains("Seus terrenos passam 40 do saldo"), over);
        assertTrue(say(owner, "terreno expandir 1 leste").contains("saldo de 60 blocos"));
        run(owner, "terreno reduzir 2 leste", "■ 80");
    }

    @Test
    void terrenoSemLimiteDeAreaNaoGastaSaldo() throws Exception {
        execute("UPDATE claims SET level = 4");
        plugin.reload();
        settle();
        run(owner, "terreno expandir 100 todos", "■ 44100 blocos");
        String text = say(owner, "terreno saldo");
        assertTrue(text.contains("0 de 3.000 em uso"), text);
        assertTrue(text.contains("1 terreno(s) sem limite de área não gastam"), text);
    }

    @Test
    void tutorialSoNoPrimeiroTerreno() throws Exception {
        server.getScheduler().performTicks(80);
        List<String> first = receivedUntil(owner, "Seu terreno está protegido");
        assertTrue(first.stream().anyMatch(line -> line.startsWith("●○○○○○")), first.toString());
        createClaim(owner, 100, 0, 109, 9, "Dois");
        server.getScheduler().performTicks(80);
        assertFalse(String.join("", received(owner)).contains("Seu terreno está protegido"));

        assertTrue(say(owner, "terreno tutorial crescer").contains("Faça o terreno crescer"));
        assertTrue(say(owner, "terreno tutorial menu").contains("[Terminar]"));
        assertTrue(say(owner, "terreno tutorial fim").contains("Pronto!"));
        configure("modulos.saldo", false);
        assertTrue(say(owner, "terreno tutorial").contains("●○○○○ "));
        configure("modulos.tutorial", false);
        assertFalse(say(owner, "terreno tutorial").contains("●"));
    }
}
