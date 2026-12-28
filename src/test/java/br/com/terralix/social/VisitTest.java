package br.com.terralix.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class VisitTest extends PluginTest {

    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void prepare() throws Exception {
        configure("visitas.permanencia-minima-segundos", 1);
        configure("visitas.aviso-de-entrada.repetir-depois-de-segundos", 1);
        ana = player("ana");
        bia = player("bia");
        createClaim(ana, 0, 0, 19, 19, "Vila Nova");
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

    private void open(String mode) throws InterruptedException {
        run(ana, "terreno acesso " + mode, "Visitas a Vila Nova");
    }

    private void visit() throws InterruptedException {
        walk(bia, 5, 5);
        Thread.sleep(1100);
        walk(bia, 100, 100);
        settle();
    }

    @Test
    void soRecebeQuemOAcessoPermite() throws Exception {
        assertTrue(say(bia, "terreno visitar Vila Nova").contains("Não encontrei"));
        assertTrue(say(bia, "terreno central").contains("Nenhum terreno"));

        open("publico");
        assertTrue(say(bia, "terreno central").contains("Vila Nova de ana"));
        assertTrue(say(bia, "terreno central nome:vila dono:an categoria:comercial").contains("Nenhum terreno"));
        run(ana, "terreno categoria comercial", "comercial");
        assertTrue(say(bia, "terreno central nome:vila dono:an categoria:comercial ordem:nome").contains("[comercial]"));
        travel("terreno visitar vila nova");

        bia.teleport(new Location(world, 100, 5, 100));
        open("convite");
        assertTrue(say(bia, "terreno visitar Vila").contains("Não encontrei"));
        run(ana, "terreno convidado adicionar bia", "bia pode visitar");
        travel("terreno visitar vila");
    }

    private void travel(String command) throws Exception {
        received(bia);
        // Quem é op não espera parado.
        bia.setOp(true);
        bia.performCommand(command);
        receivedUntil(bia, "Você chegou em Vila Nova");
        bia.setOp(false);
        assertTrue(bia.getLocation().getBlockX() < 20);
    }

    @Test
    void visitaComAutorizacao() throws Exception {
        open("autorizacao");
        run(bia, "terreno visitar Vila Nova", "Pedido de visita enviado");
        assertTrue(say(bia, "terreno visitar Vila Nova").contains("já pediu"));
        receivedUntil(ana, "bia quer visitar Vila Nova");
        run(ana, "terreno visita recusar bia 1", "Você recusou");
        receivedUntil(bia, "foi recusada");
        run(bia, "terreno visitar Vila Nova", "Pedido de visita enviado");
        run(ana, "terreno visita aceitar bia 1", "Você autorizou");
        receivedUntil(bia, "Você vai em 3 s");
        assertTrue(say(ana, "terreno visita aceitar bia 1").contains("não existe mais"));
    }

    /** O MockBukkit não guarda o texto do meio da tela, que é conferido em um servidor de verdade; o som sai junto com ele. */
    private static int notices(PlayerMock player) {
        int heard = player.getHeardSounds().size();
        player.clearSounds();
        return heard;
    }

    @Test
    void quemEntraNoTerrenoDeAlguemEAvisado() throws Exception {
        walk(bia, 5, 5);
        assertEquals(1, notices(bia));
        walk(bia, 6, 5);
        assertEquals(0, notices(bia), "andar lá dentro não repete o aviso");

        walk(bia, 100, 100);
        walk(bia, 5, 5);
        assertEquals(0, notices(bia), "voltar logo em seguida também não");
        walk(bia, 100, 100);
        Thread.sleep(1100);
        walk(bia, 5, 5);
        assertEquals(1, notices(bia));

        ana.teleport(new Location(world, 100, 5, 100));
        walk(ana, 5, 5);
        assertEquals(0, notices(ana), "o próprio terreno não chama a atenção");
    }

    @Test
    void oAvisoDeEntradaPodeSerDesligado() throws Exception {
        run(bia, "terreno preferencias aviso-ao-entrar", "nome do terreno");
        walk(bia, 5, 5);
        assertEquals(0, notices(bia));
    }

    @Test
    void visitasEntramNoLivroENasConquistas() throws Exception {
        run(ana, "terreno boasvindas Olá, visitante!", "Quem entrar vai ler");
        received(ana);
        walk(bia, 5, 5);
        assertTrue(String.join("\n", received(bia)).contains("Vila Nova: Olá, visitante!"));
        assertTrue(String.join("\n", received(ana)).contains("bia está visitando"));
        Thread.sleep(1100);
        walk(bia, 100, 100);
        receivedUntil(ana, "Conquista desbloqueada: Pode entrar");

        run(ana, "terreno visitantes", "1 visita(s) de 1 pessoa(s)");
        // Uma passagem rápida não conta.
        walk(bia, 5, 5);
        walk(bia, 100, 100);
        settle();
        assertEquals(List.of("1"), query("SELECT COUNT(*) FROM claim_visits"));
        // Nem a presença de quem é do terreno.
        assertEquals(List.of(bia.getUniqueId().toString()), query("SELECT DISTINCT visitor_uuid FROM claim_visits"));
    }

    @Test
    void bloqueadoNaoEntraNemAPe() throws Exception {
        run(ana, "terreno bloquear bia", "bia não entra mais");
        walk(bia, 5, 5);
        assertEquals(100, bia.getLocation().getBlockX());
        open("publico");
        assertTrue(say(bia, "terreno visitar Vila Nova").contains("Você foi bloqueado"));
        assertFalse(bia.teleport(new Location(world, 5, 5, 5)));

        run(ana, "terreno desbloquear bia", "pode entrar em Vila Nova de novo");
        walk(bia, 5, 5);
        assertEquals(5, bia.getLocation().getBlockX());
        // Quem está dentro na hora do bloqueio é levado para fora.
        run(ana, "terreno bloquear bia", "bia não entra mais");
        settle();
        assertFalse(plugin.getServer().getPlayerExact("bia").getLocation().getBlockX() == 5);
    }

    @Test
    void avaliacaoExigeVisitaEMudaAReputacao() throws Exception {
        walk(bia, 5, 5);
        run(bia, "terreno avaliar 5 Lindo", "Conheça o terreno antes");
        walk(bia, 100, 100);
        visit();
        walk(bia, 5, 5);
        run(bia, "terreno avaliar 5 Muito bonito", "Você deu nota 5");
        run(ana, "terreno avaliacoes", "Muito bonito");
        run(bia, "terreno reputacao ana", "+2 por uma avaliação");
        // A nota nova toma o lugar da antiga.
        run(bia, "terreno avaliar 1", "Você deu nota 1");
        run(bia, "terreno reputacao ana", "-2 por uma avaliação");
        assertTrue(say(ana, "terreno avaliar 5").contains("Você faz parte"));
    }

    @Test
    void favoritos() throws Exception {
        open("publico");
        run(bia, "terreno favorito adicionar Vila Nova", "está nos seus favoritos");
        assertTrue(say(bia, "terreno favorito adicionar Vila Nova").contains("já está"));
        assertTrue(say(bia, "terreno favoritos").contains("Vila Nova de ana"));
        plugin.reload();
        settle();
        assertTrue(say(bia, "terreno favoritos").contains("Vila Nova de ana"));
        run(bia, "terreno favorito remover Vila Nova", "saiu dos seus favoritos");
        assertTrue(say(bia, "terreno favoritos").contains("Você não tem"));
    }

    @Test
    void insistenciaAvisaODono() throws Exception {
        walk(bia, 5, 5);
        received(ana);
        for (int i = 0; i < 8; i++) {
            cancelled(new BlockBreakEvent(world.getBlockAt(5, 4, 5), bia));
        }
        assertEquals(1, received(ana).stream().filter(m -> m.contains("está insistindo")).count());
        run(ana, "terreno preferencias alerta-de-invasao", "Desligado");
        settle();
        assertEquals(List.of("1"), query("SELECT COUNT(*) FROM claim_logs WHERE action = 'INTRUSION'"));
    }
}
