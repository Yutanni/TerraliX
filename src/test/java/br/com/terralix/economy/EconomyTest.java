package br.com.terralix.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class EconomyTest extends PluginTest {

    private FakeEconomy economy;
    private PlayerMock ana;

    @BeforeEach
    void prepare() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        ana = player("ana");
    }

    @Test
    void criarEExpandirCobramPorBloco() throws Exception {
        configure("economia.criar-por-bloco", 2);
        configure("economia.expandir-por-bloco", 3);
        economy.set(ana.getUniqueId(), 100);

        select(ana, 0, 0, 9, 9);
        assertTrue(String.join("\n", received(ana)).contains("Isto custa $200, e você tem $100"));
        assertEquals(List.of("0"), query("SELECT COUNT(*) FROM claims"));

        economy.set(ana.getUniqueId(), 230);
        createClaim(ana, 0, 0, 9, 9, "Casa");
        assertEquals(30, economy.balance(ana.getUniqueId()));

        run(ana, "terreno expandir 1 leste", "agora tem ■ 110");
        assertEquals(0, economy.balance(ana.getUniqueId()));
        // Reduzir é de graça e não devolve nada.
        run(ana, "terreno reduzir 1 leste", "agora tem ■ 100");
        assertEquals(0, economy.balance(ana.getUniqueId()));
    }

    @Test
    void semModuloNaoCobra() throws Exception {
        configure("economia.criar-por-bloco", 2);
        configure("modulos.economia", false);

        createClaim(ana, 0, 0, 9, 9, "Casa");
        assertTrue(say(ana, "terreno loja").contains("desativada"));
    }

    @Test
    void lojaAumentaOsLimitesAteOMaximo() throws Exception {
        createClaim(ana, 0, 0, 9, 9, "Casa");
        economy.set(ana.getUniqueId(), 100_000);
        assertTrue(say(ana, "terreno loja").contains("+500 blocos de área máxima - $2500"));

        assertTrue(say(ana, "terreno comprar area").contains("Comprar +500 blocos"));
        run(ana, "terreno comprar confirmar", "Você comprou +500 blocos");
        assertEquals(97_500, economy.balance(ana.getUniqueId()));
        assertTrue(say(ana, "terreno info").contains("Acampamento, até 1500 blocos"));
        assertTrue(say(ana, "terreno comprar confirmar").contains("Não há nada para confirmar"));

        for (int i = 0; i < 3; i++) {
            say(ana, "terreno comprar terrenos");
            run(ana, "terreno comprar confirmar", "Você comprou +1 terreno");
        }
        assertTrue(say(ana, "terreno comprar terrenos").contains("já comprou 3"));
        assertEquals(List.of("3"), query("SELECT claims FROM player_extras"));
        assertTrue(say(ana, "terreno listar").contains("(1 de 6)"));

        plugin.reload();
        settle();
        assertTrue(say(ana, "terreno listar").contains("(1 de 6)"));
        assertTrue(say(ana, "terreno info").contains("até 1500 blocos"));
    }

    @Test
    void semEconomiaALojaExplica() throws Exception {
        createClaim(ana, 0, 0, 9, 9, "Casa");
        economy.available = false;
        assertTrue(say(ana, "terreno comprar area").contains("está sem economia"));
    }

    @Test
    void evoluirPodeCustarDinheiro() throws Exception {
        configure("niveis.2.nome", "N2");
        configure("niveis.2.dinheiro", 700);
        configure("niveis.2.dias", 0);
        createClaim(ana, 0, 0, 9, 9, "Casa");
        ana.setLevel(30);
        economy.set(ana.getUniqueId(), 500);
        assertTrue(say(ana, "terreno evoluir").contains("Isto custa $700"));

        economy.set(ana.getUniqueId(), 1000);
        assertTrue(say(ana, "terreno evoluir").contains("Evoluir custa $700"));
        run(ana, "terreno evoluir confirmar", "agora é N2");
        assertEquals(300, economy.balance(ana.getUniqueId()));
        assertEquals(0, ana.getLevel());
    }
}
