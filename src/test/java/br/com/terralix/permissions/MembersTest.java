package br.com.terralix.permissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Terreno de {@code owner} de 0, 0 a 9, 9, com o dono dentro. */
class MembersTest extends PluginTest {

    private PlayerMock owner;

    @BeforeEach
    void createClaim() throws Exception {
        owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
    }

    @Test
    void trustConvidaEUntrustTira() throws Exception {
        PlayerMock friend = server.addPlayer();
        assertTrue(breakDenied(friend));

        run(owner, "trust " + friend.getName(), "Convite enviado para " + friend.getName() + " como Construtor");
        receivedUntil(friend, "convidou você para o terreno Casa como Construtor. Vale por 24 h. [Aceitar] [Recusar]");
        assertTrue(breakDenied(friend), "Só vale depois de aceitar");
        run(friend, "terreno convite aceitar 1", "Você agora é Construtor no terreno Casa");
        receivedUntil(owner, friend.getName() + " entrou no terreno Casa");
        assertFalse(breakDenied(friend));

        plugin.reload();
        assertFalse(breakDenied(friend));
        run(owner, "untrust " + friend.getName(), "não faz mais parte de Casa");
        receivedUntil(friend, "não faz mais parte do terreno Casa");
        assertTrue(breakDenied(friend));
        assertTrue(query("SELECT player_uuid FROM claim_members").isEmpty());
    }

    @Test
    void membroUsaPortasMasNaoConstroi() throws Exception {
        PlayerMock member = join(owner, "membro");
        block(5, 5).setType(Material.OAK_DOOR);

        assertEquals(Event.Result.ALLOW, click(member, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        block(5, 5).setType(Material.CHEST);
        assertEquals(Event.Result.DENY, click(member, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        assertTrue(breakDenied(member));

        run(owner, "terreno permissao cargo membro baus permitir", "Membro agora pode: baus");
        assertEquals(Event.Result.ALLOW, click(member, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        run(owner, "terreno permissao jogador " + member.getName() + " baus negar", "não pode mais: baus");
        plugin.reload();
        assertEquals(Event.Result.DENY, click(member, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        run(owner, "terreno permissao jogador " + member.getName() + " tudo padrao", "voltou ao padrão em: tudo");
        assertEquals(Event.Result.ALLOW, click(member, Action.RIGHT_CLICK_BLOCK, block(5, 5)).useInteractedBlock());
        assertEquals(1, query("SELECT id FROM claim_permissions").size());
    }

    @Test
    void visitantePodeReceberUmaPermissaoSemSerMembro() throws Exception {
        PlayerMock visitor = server.addPlayer();
        run(owner, "terreno permissao jogador " + visitor.getName() + " quebrar permitir", "agora pode: quebrar");
        assertFalse(breakDenied(visitor));
        String table = say(owner, "terreno permissao");
        assertTrue(table.contains("Visitante: ✘construir ✘quebrar"), table);
        assertTrue(table.contains(visitor.getName() + ": ✘construir ✔quebrar"), table);

        assertTrue(say(owner, "terreno permissao cargo rei tudo permitir").contains("Cargos: visitante"));
        assertTrue(say(owner, "terreno permissao cargo membro voar permitir").contains("Permissões: construir"));
        assertTrue(say(owner, "terreno permissao cargo membro tudo talvez").contains("permitir, negar ou padrao"));
        assertTrue(say(owner, "terreno permissao jogador Ninguem tudo permitir").contains("Ninguém chamado Ninguem"));
    }

    @Test
    void cadaCargoSoMandaEmQuemEstaAbaixo() throws Exception {
        PlayerMock admin = join(owner, "administrador");
        PlayerMock moderator = join(owner, "moderador");
        PlayerMock member = join(owner, "membro");

        run(admin, "terreno membro promover " + member.getName(), member.getName() + " agora é Construtor");
        run(admin, "terreno membro promover " + member.getName(), "agora é Moderador");
        assertTrue(say(admin, "terreno membro promover " + member.getName())
                .contains("não pode mexer no cargo Administrador"));
        assertTrue(say(admin, "terreno membro cargo " + admin.getName() + " membro").contains("não pode mexer"));
        assertTrue(say(admin, "terreno membro remover " + owner.getName()).contains("é o dono"));
        for (String command : List.of("deletar", "abandonar", "transferir " + admin.getName())) {
            assertTrue(say(admin, "terreno " + command).contains("Seu cargo neste terreno não permite"), command);
        }
        run(admin, "terreno nome Vila", "agora se chama Vila");

        assertTrue(say(moderator, "terreno membro remover " + member.getName()).contains("não permite"));
        assertTrue(say(moderator, "terreno permissao cargo membro tudo negar").contains("não pode mexer no cargo Membro"));
        run(moderator, "terreno permissao cargo visitante portas permitir", "Visitante agora pode: portas");
        assertTrue(say(member, "terreno membro listar").contains("Membros de Vila (3 de 10)"));

        run(owner, "terreno membro rebaixar " + member.getName(), "agora é Construtor");
        run(owner, "terreno membro cargo " + member.getName() + " administrador", "agora é Administrador");
        assertTrue(say(owner, "terreno membro promover " + member.getName()).contains("já tem o cargo mais alto"));
    }

    @Test
    void ninguemDaOQueNaoTem() throws Exception {
        PlayerMock admin = join(owner, "administrador");
        PlayerMock member = join(owner, "membro");
        run(owner, "terreno permissao cargo administrador baus negar", "não pode mais: baus");

        assertTrue(say(admin, "terreno permissao jogador " + member.getName() + " baus permitir")
                .contains("que você mesmo não tem"));
        run(admin, "terreno permissao jogador " + member.getName() + " construir permitir", "agora pode: construir");
        run(admin, "terreno permissao jogador " + member.getName() + " tudo negar", "não pode mais: tudo");
    }

    @Test
    void convitesTemLimiteRecusaECancelamento() throws Exception {
        replace("config.yml", "pendentes-por-terreno: 5", "pendentes-por-terreno: 2");
        plugin.reload();
        PlayerMock first = server.addPlayer();
        PlayerMock second = server.addPlayer();
        PlayerMock third = server.addPlayer();
        run(owner, "terreno membro adicionar " + first.getName(), "como Membro");
        run(owner, "terreno membro adicionar " + second.getName(), "Convite enviado");
        assertTrue(say(owner, "trust " + first.getName()).contains("já tem um convite"));
        assertTrue(say(owner, "trust " + third.getName()).contains("convites demais"));
        assertTrue(say(owner, "trust " + owner.getName()).contains("já faz parte"));

        // O convite é de outra pessoa.
        assertTrue(say(third, "terreno convite aceitar 1").contains("não existe mais"));
        run(first, "terreno convite recusar 1", "Você recusou o convite");
        receivedUntil(owner, first.getName() + " recusou o convite");
        run(owner, "terreno membro cancelar " + second.getName(), "foi cancelado");
        assertTrue(say(second, "terreno convites").contains("não tem convites"));
        assertTrue(say(second, "terreno convite aceitar 2").contains("não existe mais"));

        owner.performCommand("terreno membro convites");
        String history = String.join("\n", receivedUntil(owner, first.getName() + " como Membro"));
        assertTrue(history.contains("por " + owner.getName() + ": cancelado"), history);
        assertTrue(history.contains("por " + owner.getName() + ": recusado"), history);
    }

    @Test
    void conviteVenceEAvisaOsDois() throws Exception {
        PlayerMock friend = server.addPlayer();
        run(owner, "trust " + friend.getName(), "Convite enviado");
        execute("UPDATE claim_invites SET expires_at = 1");
        plugin.reload();
        received(friend);

        assertTrue(say(friend, "terreno convite aceitar 1").contains("não existe mais"));
        // Vencido, já não impede outro, mesmo antes de o aviso sair.
        run(owner, "trust " + friend.getName(), "Convite enviado");
        assertEquals(List.of("EXPIRED", "PENDING"), query("SELECT status FROM claim_invites ORDER BY id"));
        server.getScheduler().performTicks(20 * 60);
        receivedUntil(friend, "O convite para o terreno Casa expirou");
        receivedUntil(owner, "expirou sem resposta");
        run(friend, "terreno convite aceitar 2", "Você agora é Construtor");
    }

    @Test
    void conviteEsperaQuemEstaForaESobreviveAoReinicio() throws Exception {
        PlayerMock friend = server.addPlayer();
        friend.disconnect();
        run(owner, "trust " + friend.getName(), "vai ver o convite quando entrar");
        plugin.reload();
        received(friend);

        friend.reconnect();
        receivedUntil(friend, "convidou você para o terreno Casa");
        run(friend, "terreno convite aceitar 1", "Você agora é Construtor");
    }

    @Test
    void limiteDeMembrosContaOsConvites() throws Exception {
        replace("config.yml", "    membros: 10", "    membros: 1");
        plugin.reload();
        PlayerMock friend = server.addPlayer();
        run(owner, "trust " + friend.getName(), "Convite enviado");
        assertTrue(say(owner, "trust " + server.addPlayer().getName()).contains("Não há mais vagas"));
        run(friend, "terreno convite aceitar 1", "Você agora é");
        assertTrue(say(owner, "trust " + server.addPlayer().getName()).contains("Não há mais vagas"));
    }

    @Test
    void sairCancelaOsConvitesQueAPessoaFez() throws Exception {
        PlayerMock admin = join(owner, "administrador");
        PlayerMock guest = server.addPlayer();
        run(admin, "trust " + guest.getName(), "Convite enviado");

        assertTrue(say(owner, "terreno sair").contains("Você é o dono"));
        assertTrue(say(admin, "terreno sair confirmar").contains("nada para confirmar"));
        assertTrue(say(admin, "terreno sair").contains("Sair de Casa?"));
        run(admin, "terreno sair confirmar", "não faz mais parte do terreno Casa");
        receivedUntil(owner, admin.getName() + " saiu do terreno Casa");
        assertTrue(breakDenied(admin));
        for (int i = 0; i < 100 && !query("SELECT status FROM claim_invites WHERE id = 2").contains("CANCELLED"); i++) {
            Thread.sleep(10);
        }
        server.getScheduler().performTicks(2);
        assertTrue(say(guest, "terreno convite aceitar 2").contains("não existe mais"));
    }

    @Test
    void semOModuloOsCargosContinuamMasNinguemMudaALista() throws Exception {
        PlayerMock friend = join(owner, "construtor");
        replace("config.yml", "  membros: true", "  membros: false");
        plugin.reload();

        assertFalse(breakDenied(friend));
        assertTrue(say(owner, "untrust " + friend.getName()).contains("membros estão desativados"));
        assertTrue(say(owner, "terreno membro listar").contains("membros estão desativados"));
    }

    private boolean breakDenied(PlayerMock player) {
        return cancelled(new BlockBreakEvent(block(5, 5), player));
    }
}
