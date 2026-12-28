package br.com.terralix.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.time.Duration;
import java.util.List;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Tamanho, nível, transferência e abandono do terreno de {@code owner}, de 0, 0 a 9, 9. */
class LandTest extends PluginTest {

    private PlayerMock owner;
    private PlayerMock other;

    @BeforeEach
    void createClaim() throws Exception {
        owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
        other = server.addPlayer();
    }

    @Test
    void expandeEReduzNaDirecaoEscolhida() throws Exception {
        assertFalse(breakDenied(other, 12, 5));
        run(owner, "terreno expandir 5 leste", "Casa agora tem ■ 150 blocos (15×10)");
        assertTrue(breakDenied(other, 12, 5));
        run(owner, "terreno expandir 1 todos", "■ 204 blocos (17×12)");
        run(owner, "terreno reduzir 6 leste", "não está mais protegido");
        assertFalse(breakDenied(other, 12, 5));
        plugin.reload();
        assertEquals(List.of("-1,-1,9,10"),
                query("SELECT min_x || ',' || min_z || ',' || max_x || ',' || max_z FROM claims"));
    }

    @Test
    void recusaTamanhosInvalidos() throws Exception {
        createClaim(other, 15, 0, 24, 9, "Vizinho");

        assertTrue(say(owner, "terreno expandir 6 leste").contains("invade outro terreno"));
        assertTrue(say(owner, "terreno expandir 91 sul").contains("1010 blocos (10×101), e o limite é 1000"));
        assertTrue(say(owner, "terreno reduzir 6 norte").contains("pelo menos 5"));
        assertTrue(say(owner, "terreno reduzir 10 norte").contains("não tem esse tanto"));
        assertTrue(say(owner, "terreno expandir 1 cima").contains("Direções: norte, sul"));
        run(owner, "terreno expandir 5 leste", "(15×10)");
    }

    @Test
    void duasAlteracoesAoMesmoTempoNaoSeMisturam() throws Exception {
        received(owner);
        owner.performCommand("terreno expandir 1 leste");
        owner.performCommand("terreno expandir 1 leste");
        List<String> messages = receivedUntil(owner, "agora tem ■ 110");
        assertTrue(messages.getFirst().contains("ainda está sendo salva"), messages.toString());
        run(owner, "terreno expandir 1 leste", "■ 120");
    }

    @Test
    void evoluirExigeTempoEExperiencia() throws Exception {
        String refusal = say(owner, "terreno evoluir");
        assertTrue(refusal.contains("De Acampamento para Vila: até 3000 blocos, 15 membros e 5 subterrenos"), refusal);
        assertTrue(refusal.contains("mais 3 dia(s)"), refusal);
        assertTrue(refusal.contains("30 níveis de experiência e tem 0"), refusal);
        assertTrue(say(owner, "terreno evoluir confirmar").contains("nada para confirmar"));

        execute("UPDATE claims SET created_at = " + (System.currentTimeMillis() - Duration.ofDays(4).toMillis()));
        plugin.reload();
        owner.setLevel(35);
        assertTrue(say(owner, "terreno evoluir").contains("gasta 30 níveis"));
        run(owner, "terreno evoluir confirmar", "Casa agora é Vila!");
        assertEquals(5, owner.getLevel());
        assertEquals(List.of("2"), query("SELECT level FROM claims"));
        run(owner, "terreno expandir 91 sul", "■ 1010 blocos");
        assertTrue(say(owner, "terreno info").contains("Nível: Vila, até 3000 blocos"));
    }

    @Test
    void reinoNaoTemLimiteDeAreaNemDeMembros() throws Exception {
        execute("UPDATE claims SET level = 3, created_at = 1");
        plugin.reload();
        owner.setLevel(100);
        String next = say(owner, "terreno evoluir");
        assertTrue(next.contains("De Cidade para Reino: até ∞ blocos, ∞ membros e 20 subterrenos"), next);
        run(owner, "terreno evoluir confirmar", "Casa agora é Reino!");

        run(owner, "terreno expandir 1000 todos", "■ 4040100 blocos (2010×2010)");
        assertTrue(breakDenied(other, 1009, -1000));
        assertFalse(breakDenied(other, 1010, 0));
        plugin.reload();
        assertTrue(breakDenied(other, 1009, -1000));

        execute("""
                WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 60)
                INSERT INTO claim_members
                SELECT 1, printf('00000000-0000-0000-0000-%012d', i), 'MEMBER', 'x', 1 FROM n""");
        plugin.reload();
        join(owner, "membro");
        assertTrue(say(owner, "terreno membro listar").contains("(61 de ∞)"));
        String info = say(owner, "terreno info");
        assertTrue(info.contains("Nível: Reino, até ∞ blocos"), info);
        assertTrue(info.contains("Membros: 61 de ∞. Subterrenos: 0 de 20"), info);
    }

    @Test
    void transferePraQuemAceita() throws Exception {
        PlayerMock friend = join(owner, "construtor");
        PlayerMock guest = server.addPlayer();
        run(owner, "trust " + guest.getName(), "Convite enviado");
        assertTrue(say(owner, "terreno transferir Ninguem").contains("precisa estar no servidor"));
        assertTrue(say(owner, "terreno transferir " + other.getName()).contains("Você perde o acesso"));
        assertTrue(say(owner, "terreno transferir confirmar").contains("Esperando"));
        assertTrue(say(friend, "terreno transferencia aceitar").contains("Ninguém está passando"));
        run(other, "terreno transferencia aceitar", "O terreno Casa agora é seu");
        receivedUntil(owner, "agora é de " + other.getName());

        assertTrue(breakDenied(owner, 5, 5));
        assertFalse(breakDenied(other, 5, 5));
        // Os membros ficam; os convites do dono antigo, não.
        assertFalse(breakDenied(friend, 5, 5));
        assertTrue(say(guest, "terreno convite aceitar 2").contains("não existe mais"));
        plugin.reload();
        assertTrue(say(guest, "terreno convites").contains("não tem convites"));
        assertTrue(say(owner, "terreno nome Volta").contains("não é seu"));
    }

    @Test
    void transferenciaRespeitaOsLimitesDeQuemRecebe() throws Exception {
        createClaim(other, 100, 0, 109, 9, "casa");
        assertTrue(say(owner, "terreno transferir " + other.getName()).contains("já tem um terreno chamado Casa"));
        run(other, "terreno nome Outra", "agora se chama Outra");
        createClaim(other, 120, 0, 129, 9, "B");
        createClaim(other, 140, 0, 149, 9, "C");
        assertTrue(say(owner, "terreno transferir " + other.getName()).contains("já tem o máximo de terrenos"));
        assertTrue(say(owner, "terreno transferir " + owner.getName()).contains("já é dono"));
    }

    @Test
    void recusarATransferenciaNaoMudaNada() throws Exception {
        say(owner, "terreno transferir " + other.getName());
        say(owner, "terreno transferir confirmar");
        assertTrue(say(other, "terreno transferencia recusar").contains("Você recusou o terreno"));
        assertTrue(String.join("", received(owner)).contains("recusou o terreno"));
        assertTrue(say(other, "terreno transferencia aceitar").contains("Ninguém está passando"));
        assertFalse(breakDenied(owner, 5, 5));
    }

    @Test
    void abandonarLiberaAAreaEAAdministracaoRestaura() throws Exception {
        PlayerMock friend = join(owner, "construtor");
        assertTrue(say(owner, "terreno deletar confirmar").contains("Não há exclusão"));
        assertTrue(say(owner, "terreno abandonar").contains("Por 30 dias"));
        run(owner, "terreno abandonar confirmar", "Você abandonou Casa");
        assertFalse(breakDenied(other, 5, 5));
        plugin.reload();
        assertFalse(breakDenied(other, 5, 5));
        createClaim(owner, 100, 0, 109, 9, "Casa");
        createClaim(other, 5, 5, 14, 14, "Nova");

        PlayerMock admin = admin();
        run(admin, "terreno admin abandonados", "#1 Casa de " + owner.getName() + ", em world (0, 0)");
        run(admin, "terreno admin restaurar 7", "Não há terreno abandonado com o número 7");
        run(admin, "terreno admin restaurar 1", "já tem outro terreno");
        say(other, "terreno deletar");
        run(other, "terreno deletar confirmar", "excluído");
        // O dono já usou o nome em outro terreno.
        run(admin, "terreno admin restaurar 1", "O terreno Terreno 1 voltou para " + owner.getName());
        assertTrue(breakDenied(other, 5, 5));
        assertFalse(breakDenied(friend, 5, 5));
        plugin.reload();
        assertFalse(breakDenied(friend, 5, 5));
        assertTrue(say(other, "terreno admin abandonados").isEmpty() || !other.hasPermission("terralix.admin.restaurar"));
    }

    @Test
    void abandonadosAntigosSaoApagadosComRegistro() throws Exception {
        say(owner, "terreno abandonar");
        run(owner, "terreno abandonar confirmar", "Você abandonou Casa");
        execute("UPDATE claims SET abandoned_at = " + (System.currentTimeMillis() - Duration.ofDays(29).toMillis()));
        plugin.reload();
        run(admin(), "terreno admin abandonados", "#1 Casa");
        execute("UPDATE claims SET abandoned_at = " + (System.currentTimeMillis() - Duration.ofDays(31).toMillis()));
        plugin.reload();
        run(admin(), "terreno admin abandonados", "Não há terrenos abandonados");
        assertEquals(List.of("CLAIM_PURGED"), query("SELECT action FROM claim_logs ORDER BY id DESC LIMIT 1"));
    }

    @Test
    void saldoDeBlocosLimitaASoma() throws Exception {
        configure("saldo.inicial", 250);
        createClaim(owner, 100, 0, 109, 9, "Dois");
        assertTrue(say(owner, "terreno listar").contains("Blocos usados: 200 de 250"));
        assertTrue(say(owner, "terreno expandir 6 leste").contains("saldo de 250 blocos"));
        run(owner, "terreno expandir 5 leste", "■ 150");
        select(owner, 200, 0, 209, 9);
        receivedUntil(owner, "saldo de 250 blocos");
    }

    private boolean breakDenied(PlayerMock player, int x, int z) {
        return cancelled(new BlockBreakEvent(block(x, z), player));
    }
}
