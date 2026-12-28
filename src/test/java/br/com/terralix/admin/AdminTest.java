package br.com.terralix.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class AdminTest extends PluginTest {

    private PlayerMock ana;
    private PlayerMock chefe;

    @BeforeEach
    void prepare() throws Exception {
        ana = player("ana");
        chefe = player("chefe");
        chefe.setOp(true);
        createClaim(ana, 0, 0, 19, 19, "Vila Nova");
        received(ana);
        received(chefe);
    }

    @Test
    void consultas() throws Exception {
        assertTrue(say(chefe, "terreno admin listar").contains("#1 Vila Nova de ana"));
        assertTrue(say(chefe, "terreno admin visualizar ana").contains("(1)"));
        assertTrue(say(chefe, "terreno admin visualizar chefe").contains("(0)"));
        assertTrue(say(chefe, "terreno admin sobreposicoes").contains("Nenhum terreno"));
        run(chefe, "terreno admin estatisticas", "Registros guardados");
        run(chefe, "terreno admin historico", "criou o terreno");
        chefe.teleport(ana.getLocation());
        PlayerMock bia = player("bia");
        assertTrue(say(chefe, "terreno admin permissoes bia").contains("bia em Vila Nova (Visitante)"));
        // Quem não é da administração não vê nada disso.
        assertFalse(say(bia, "terreno admin listar").contains("Vila Nova"));
    }

    @Test
    void deletaEPermiteRestaurar() throws Exception {
        assertTrue(say(chefe, "terreno admin deletar confirmar").contains("Não há nada"));
        assertTrue(say(chefe, "terreno admin deletar 99").contains("Não há terreno com o número 99"));
        assertTrue(say(chefe, "terreno admin deletar 1").contains("Tirar Vila Nova de ana?"));
        run(chefe, "terreno admin deletar confirmar", "não é mais de ninguém");
        receivedUntil(ana, "A administração tirou Vila Nova");
        assertTrue(say(chefe, "terreno admin listar").contains("(0)"));
        run(chefe, "terreno admin restaurar 1", "voltou para ana");
    }

    @Test
    void transfereEExpande() throws Exception {
        PlayerMock bia = player("bia");
        run(chefe, "terreno admin transferir 1 bia", "bia");
        receivedUntil(bia, "Vila Nova");
        assertEquals(List.of(bia.getUniqueId().toString()), query("SELECT owner_uuid FROM claims"));

        run(chefe, "terreno admin expandir 1 5", "Vila Nova");
        assertEquals(List.of("-5"), query("SELECT min_x FROM claims"));
        createClaim(ana, 40, 0, 59, 19, "Outro");
        assertTrue(say(chefe, "terreno admin expandir 1 30").contains("outro terreno"));
    }

    @Test
    void forcaEntradaDeQuemFoiBloqueado() throws Exception {
        PlayerMock bia = player("bia");
        run(ana, "terreno bloquear bia", "bia não entra mais");
        settle();
        bia.teleport(new Location(world, 100, 5, 100));
        run(chefe, "terreno admin forcarentrada bia 1", "bia está em Vila Nova");
        assertTrue(bia.getLocation().getBlockX() < 20);
        assertTrue(say(chefe, "terreno admin forcarentrada ninguem 1").contains("não está no servidor"));

        run(chefe, "terreno admin ir 1", "Você chegou em Vila Nova");
    }

    @Test
    void ajustaReputacao() throws Exception {
        // Uma conquista também daria pontos.
        configure("modulos.conquistas", false);
        execute("DELETE FROM player_reputation");
        run(chefe, "terreno admin reputacao ana 25 organizou o evento", "ana agora tem 25");
        run(chefe, "terreno admin reputacao ana -5", "ana agora tem 20");
    }

    @Test
    void associaTerrenosDeUmMundoQueSumiu() throws Exception {
        String lost = UUID.randomUUID().toString();
        assertTrue(say(chefe, "terreno admin mundos").contains("world: 1 terreno"));
        assertTrue(say(chefe, "terreno admin mundos associar " + world.getUID() + " world").contains("ainda existe"));
        execute("UPDATE claims SET world_uuid = '" + lost + "'");
        plugin.reload();
        settle();
        assertTrue(say(chefe, "terreno admin mundos").contains("não existe mais: 1"));
        assertTrue(say(chefe, "terreno admin mundos associar " + lost + " marte").contains("Não encontrei"));
        run(chefe, "terreno admin mundos associar " + lost + " world", "agora ficam em world");
        assertTrue(say(ana, "terreno info").contains("Vila Nova"));
    }
}
