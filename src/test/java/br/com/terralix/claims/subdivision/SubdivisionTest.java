package br.com.terralix.claims.subdivision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Terreno de {@code owner} de 0, 0 a 19, 19. Os cliques são na altura 4. */
class SubdivisionTest extends PluginTest {

    private PlayerMock owner;

    @BeforeEach
    void createClaim() throws Exception {
        owner = server.addPlayer();
        createClaim(owner, 0, 0, 19, 19, "Prédio");
    }

    @Test
    void criaComDoisCliquesDentroDoTerreno() throws Exception {
        assertTrue(say(owner, "terreno sub criar Loja").contains("dois cantos dentro de Prédio"));
        select(owner, 2, 2, 25, 6);
        assertTrue(String.join("\n", received(owner)).contains("Clique dentro de Prédio"));
        // O primeiro canto continua valendo.
        select(owner, 25, 25, 6, 6);
        receivedUntil(owner, "Subterreno Loja criado com ■ 25 blocos");

        assertTrue(say(owner, "terreno sub listar").contains("Loja (4, 4)  ■ 25"));
        assertTrue(say(owner, "terreno info").contains("Subterrenos: 1 de 2"));
        assertTrue(say(owner, "terreno sub info").contains("não está dentro de um subterreno"));
        owner.teleport(at(3, 5, 3));
        assertTrue(say(owner, "terreno sub info").contains("De 2, 2 até 6, 6. Altura: base até topo"));
    }

    @Test
    void recusaOQueNaoCabe() throws Exception {
        create("Loja", 2, 2, 6, 6);
        assertTrue(say(owner, "terreno sub criar loja").contains("já tem um subterreno chamado loja"));
        say(owner, "terreno sub criar Sala");
        select(owner, 0, 0, 4, 4);
        receivedUntil(owner, "invade outro subterreno");
        select(owner, 10, 10, 12, 12);
        receivedUntil(owner, "Subterreno Sala criado");
        assertTrue(say(owner, "terreno sub criar Outra").contains("máximo de 2 subterrenos"));

        assertTrue(say(owner, "terreno reduzir 8 leste").contains("Um subterreno ficaria de fora"));
        run(owner, "terreno reduzir 7 leste", "(13×20)");
    }

    @Test
    void andaresFicamUmSobreOOutro() throws Exception {
        create("Térreo", 2, 2, 6, 6);
        owner.teleport(at(3, 5, 3));
        assertTrue(say(owner, "terreno sub altura 9 3").contains("da menor para a maior"));
        run(owner, "terreno sub altura base 3", "vai de base até 3");
        // Agora o jogador está acima do térreo, e o clique na altura 4 pega o espaço livre.
        assertTrue(say(owner, "terreno sub info").contains("não está dentro de um subterreno"));
        create("Primeiro", 2, 2, 6, 6);
        assertEquals(List.of("4"), query("SELECT min_y FROM claim_subdivisions WHERE name = 'Primeiro'"));
        assertTrue(say(owner, "terreno sub altura base topo").contains("invade outro subterreno"));
    }

    @Test
    void permissoesValemSoNoSubterreno() throws Exception {
        PlayerMock builder = join(owner, "construtor");
        PlayerMock tenant = server.addPlayer();
        create("Loja", 2, 2, 6, 6);
        owner.teleport(at(3, 5, 3));
        assertFalse(breakDenied(builder, 4, 4));
        assertTrue(breakDenied(tenant, 4, 4));

        run(owner, "terreno sub autorizar " + tenant.getName(), "pode fazer tudo em Loja");
        run(owner, "terreno sub restrito sim", "Loja agora é restrito");
        plugin.reload();
        assertFalse(breakDenied(tenant, 4, 4));
        assertTrue(breakDenied(tenant, 10, 10));
        assertTrue(breakDenied(builder, 4, 4));
        assertFalse(breakDenied(builder, 10, 10));
        assertFalse(breakDenied(owner, 4, 4));
        assertTrue(say(owner, "terreno sub info").contains("Autorizados: " + tenant.getName()));

        // Nada atravessa a borda de um subterreno restrito.
        assertTrue(cancelled(new BlockFromToEvent(block(7, 4), block(6, 4))));
        assertTrue(cancelled(new BlockFromToEvent(block(6, 4), block(7, 4))));
        run(owner, "terreno sub permissao cargo construtor quebrar permitir", "Em Prédio/Loja, Construtor agora pode");
        assertFalse(breakDenied(builder, 4, 4));

        run(owner, "terreno sub desautorizar " + tenant.getName(), "não tem mais permissões próprias em Loja");
        assertTrue(breakDenied(tenant, 4, 4));
        run(owner, "terreno sub restrito nao", "voltou a seguir");
        assertFalse(cancelled(new BlockFromToEvent(block(7, 4), block(6, 4))));
    }

    @Test
    void renomeiaEExcluiComConfirmacao() throws Exception {
        create("Loja", 2, 2, 6, 6);
        PlayerMock member = join(owner, "membro");
        member.teleport(at(3, 5, 3));
        assertTrue(say(member, "terreno sub nome Minha").contains("Seu cargo neste terreno não permite"));
        assertTrue(say(member, "terreno sub criar Minha").contains("não permite"));
        owner.teleport(at(3, 5, 3));
        run(owner, "terreno sub nome Mercado", "agora se chama Mercado");
        run(owner, "terreno sub autorizar " + member.getName(), "pode fazer tudo");
        assertTrue(say(owner, "terreno sub deletar").contains("Excluir o subterreno Mercado?"));
        run(owner, "terreno subterreno deletar confirmar", "Subterreno Mercado excluído");
        assertTrue(breakDenied(member, 4, 4));
        assertTrue(query("SELECT id FROM claim_permissions").isEmpty());
        assertTrue(say(owner, "terreno sub deletar confirmar").contains("nada para confirmar"));
    }

    @Test
    void perderOCargoInterrompeACriacao() throws Exception {
        PlayerMock admin = join(owner, "administrador");
        assertTrue(say(admin, "terreno sub criar Loja").contains("Criando o subterreno Loja"));
        run(owner, "terreno membro rebaixar " + admin.getName(), "agora é Moderador");
        received(admin);
        select(admin, 2, 2, 6, 6);
        assertTrue(received(admin).getFirst().contains("cancelada"));
        assertTrue(query("SELECT id FROM claim_subdivisions").isEmpty());
    }

    private void create(String name, int x1, int z1, int x2, int z2) throws Exception {
        say(owner, "terreno sub criar " + name);
        select(owner, x1, z1, x2, z2);
        receivedUntil(owner, "Subterreno " + name + " criado");
    }

    private Location at(int x, int y, int z) {
        return new Location(world, x, y, z);
    }

    private boolean breakDenied(PlayerMock player, int x, int z) {
        return cancelled(new BlockBreakEvent(block(x, z), player));
    }
}
