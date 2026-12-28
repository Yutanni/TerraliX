package br.com.terralix.claims;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class ClaimCommandsTest extends PluginTest {

    @Test
    void criaMostraEGuardaOTerreno() throws Exception {
        PlayerMock owner = server.addPlayer();
        owner.performCommand("terreno criar Vila da Árvore");
        assertTrue(received(owner).getFirst().contains("vai se chamar Vila da Árvore"));
        select(owner, 9, 9, 0, 0);
        assertTrue(String.join("\n", received(owner)).contains("Primeiro canto do terreno definido"));
        receivedUntil(owner, "Você reivindicou Vila da Árvore com sucesso usando ■ 100 blocos");

        plugin.reload();
        owner.teleport(block(0, 9).getLocation());
        owner.performCommand("terreno info");

        String info = String.join("\n", received(owner));
        assertTrue(info.contains("Terreno Vila da Árvore #1"), info);
        assertTrue(info.contains("Dono: " + owner.getName()), info);
        assertTrue(info.contains("de 0, 0 até 9, 9"), info);
    }

    @Test
    void aFerramentaNaoMexeNoBloco() {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItemInMainHand(new ItemStack(Material.GOLDEN_SHOVEL));
        assertEquals(Event.Result.DENY,
                mark(player, 0, 0).useInteractedBlock());
        // O clique esquerdo é o de uma pá comum.
        assertEquals(Event.Result.ALLOW,
                click(player, Action.LEFT_CLICK_BLOCK, block(0, 0)).useInteractedBlock());

        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SHOVEL));
        received(player);
        mark(player, 9, 9);
        assertTrue(received(player).isEmpty());
    }

    @Test
    void recusaAreasInvalidas() throws Exception {
        PlayerMock owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
        PlayerMock other = server.addPlayer();

        assertRefused(other, 20, 20, 9, 9, "invade outro terreno");
        assertRefused(other, 100, 100, 103, 120, "pelo menos 5");
        assertRefused(other, 100, 100, 200, 200, "10201 blocos (101×101), e o limite é 1000");
        // Encostado, sem dividir nenhum bloco, pode.
        createClaim(other, 10, 0, 19, 9, "Vizinho");
    }

    @Test
    void respeitaQuantidadeENomes() throws Exception {
        PlayerMock owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");

        owner.performCommand("terreno criar casa");
        receivedUntil(owner, "já tem um terreno chamado casa");
        owner.performCommand("terreno criar <red>Oi");
        receivedUntil(owner, "Use até 32 caracteres");
        select(owner, 20, 0, 29, 9);
        receivedUntil(owner, "reivindicou Terreno 1 com sucesso");

        createClaim(owner, 40, 0, 49, 9, "Fazenda");
        assertRefused(owner, 60, 0, 69, 9, "máximo de 3");
    }

    @Test
    void doisPedidosAoMesmoTempoNaoPegamAMesmaArea() throws Exception {
        PlayerMock first = server.addPlayer();
        PlayerMock second = server.addPlayer();
        first.getInventory().setItemInMainHand(new ItemStack(Material.GOLDEN_SHOVEL));
        second.getInventory().setItemInMainHand(new ItemStack(Material.GOLDEN_SHOVEL));
        mark(first, 0, 0);
        mark(second, 14, 14);
        server.getScheduler().performTicks(10);

        // Sem avançar o servidor entre os dois: o banco ainda não respondeu ao primeiro.
        click(first, Action.RIGHT_CLICK_BLOCK, block(9, 9));
        click(second, Action.RIGHT_CLICK_BLOCK, block(5, 5));

        receivedUntil(second, "invade outro terreno");
        receivedUntil(first, "com sucesso");
        assertEquals(List.of(first.getUniqueId().toString()), query("SELECT owner_uuid FROM claims"));
    }

    @Test
    void soODonoAlteraEExclui() throws Exception {
        PlayerMock owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
        PlayerMock visitor = server.addPlayer();
        visitor.teleport(block(5, 5).getLocation());
        for (String command : List.of("nome Minha", "descricao Minha", "deletar")) {
            visitor.performCommand("terreno " + command);
            assertTrue(received(visitor).getLast().contains("não é seu"), command);
        }

        owner.performCommand("terreno nome Castelo");
        receivedUntil(owner, "agora se chama Castelo");
        owner.performCommand("terreno descricao Bem-vindo <click:run_command:'/op eu'>aqui");
        receivedUntil(owner, "Descrição atualizada");
        owner.performCommand("terreno info");
        String info = String.join("\n", received(owner));
        assertTrue(info.contains("Castelo"), info);
        // O texto do jogador aparece como foi escrito, sem virar botão.
        assertTrue(info.contains("<click:run_command:'/op eu'>aqui"), info);

        owner.performCommand("terreno deletar confirmar");
        assertTrue(received(owner).getLast().contains("Não há exclusão"));
        owner.performCommand("terreno deletar");
        owner.performCommand("terreno deletar confirmar");
        receivedUntil(owner, "Terreno Castelo excluído");
        assertTrue(query("SELECT name FROM claims").isEmpty());
        assertEquals(List.of("CLAIM_CREATED", "CLAIM_RENAMED", "CLAIM_DESCRIBED", "CLAIM_DELETED"), query("SELECT action FROM claim_logs ORDER BY id"));
        createClaim(visitor, 0, 0, 9, 9, "Livre");
    }

    @Test
    void mundosPermitidosEListas() throws Exception {
        PlayerMock owner = server.addPlayer();
        createClaim(owner, 0, 0, 9, 9, "Casa");
        replace("config.yml", "mundos-permitidos: []", "mundos-permitidos: [outro]");
        plugin.reload();

        assertRefused(owner, 20, 20, 29, 29, "neste mundo");
        owner.performCommand("terreno listar");
        assertTrue(received(owner).getLast().contains("○ world/Casa (4, 4)  ■ 100 (10×10)  ◇ 0  ☻ 0"));
        owner.performCommand("terreno mapa");
        assertTrue(received(owner).getLast().contains("Mostrando 1 terreno"));
        owner.performCommand("terreno cancelar");
        assertTrue(received(owner).getLast().contains("nada selecionado"));
        owner.performCommand("terreno criar");
        assertTrue(received(owner).getLast().contains("botão direito em dois cantos"));
    }

    @Test
    void botaoApertadoContaComoUmClique() {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItemInMainHand(new ItemStack(Material.GOLDEN_SHOVEL));
        mark(player, 0, 0);
        for (int x = 1; x < 20; x++) {
            server.getScheduler().performTicks(4);
            click(player, Action.RIGHT_CLICK_BLOCK, block(x, x));
        }

        assertEquals(1, received(player).size());
    }

    @Test
    void trocarDeItemCancelaASelecao() throws Exception {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItem(0, new ItemStack(Material.GOLDEN_SHOVEL));
        player.getInventory().setItem(1, new ItemStack(Material.GOLDEN_SHOVEL));
        player.getInventory().setHeldItemSlot(0);
        mark(player, 0, 0);
        received(player);

        server.getPluginManager().callEvent(new PlayerItemHeldEvent(player, 0, 1));
        assertTrue(received(player).isEmpty());
        server.getPluginManager().callEvent(new PlayerItemHeldEvent(player, 1, 2));
        assertEquals(List.of("Seleção de área para o terreno cancelada."), received(player));

        mark(player, 9, 9);
        assertTrue(received(player).getLast().contains("Primeiro canto"));
    }

    @Test
    void naoComecaDentroDeUmTerreno() throws Exception {
        createClaim(server.addPlayer(), 0, 0, 9, 9, "Casa");
        PlayerMock other = server.addPlayer();

        select(other, 5, 5, 20, 20);

        List<String> messages = received(other);
        assertTrue(messages.getFirst().contains("já faz parte do terreno Casa"), messages.toString());
        assertTrue(messages.getLast().contains("Primeiro canto"), messages.toString());
    }

    @Test
    void protegerEntregaUmaPaDeCadaVez() {
        PlayerMock player = server.addPlayer();
        player.performCommand("proteger");
        assertTrue(received(player).getFirst().contains("Você recebeu a Pá de Proteção"));
        ItemStack shovel = player.getInventory().getItem(0);
        assertEquals(Material.GOLDEN_SHOVEL, shovel.getType());
        assertEquals("Pá de Proteção",
                PlainTextComponentSerializer.plainText().serialize(shovel.getItemMeta().displayName()));

        player.performCommand("proteger");
        assertTrue(received(player).getFirst().contains("já tem uma"));
        player.getInventory().clear();
        player.performCommand("proteger");
        assertTrue(received(player).getFirst().contains("Espere um minuto"));
        assertTrue(player.getInventory().isEmpty());
    }

    @Test
    void listaOrdenaESeparaEmPaginas() throws Exception {
        replace("config.yml", "quantidade: 3", "quantidade: 20");
        plugin.reload();
        PlayerMock owner = server.addPlayer();
        for (int i = 1; i <= 10; i++) {
            createClaim(owner, i * 100, 0, i * 100 + 4 + i, 9, "Lote " + (char) ('A' + i - 1));
        }

        owner.performCommand("terreno listar");
        List<String> first = received(owner);
        assertEquals("▼ Lista dos terrenos de " + owner.getName() + " (10 de 20):", first.get(0));
        assertTrue(first.get(1).startsWith("Blocos usados: 1050 de 3000"), first.toString());
        assertEquals(" (mundo/tamanho/subterrenos/nome)", first.get(2));
        assertTrue(first.get(3).contains("Lote A"), first.toString());
        assertEquals(3 + 8 + 1, first.size());
        assertEquals("Página 1/2 ► (1 2)", first.getLast());

        owner.performCommand("terreno listar tamanho 2");
        List<String> last = received(owner);
        assertTrue(last.get(3).contains("Lote B"), last.toString());
        assertTrue(last.get(4).contains("Lote A (102, 4)  ■ 60 (6×10)"), last.toString());
        assertEquals("Página 2/2 ◄ (1 2)", last.getLast());
        owner.performCommand("terreno listar nome 99");
        assertEquals(last.getLast(), received(owner).getLast());
    }

    @Test
    void bypassSoComPermissaoEComRegistro() throws Exception {
        createClaim(server.addPlayer(), 0, 0, 9, 9, "Casa");
        PlayerMock player = server.addPlayer();
        player.performCommand("terreno admin bypass");
        assertFalse(String.join("", received(player)).contains("Bypass ligado"));

        PlayerMock admin = admin();
        admin.teleport(block(5, 5).getLocation());
        admin.performCommand("terreno admin bypass");
        received(admin);
        admin.performCommand("terreno nome Revisado");
        receivedUntil(admin, "agora se chama Revisado");

        admin.performCommand("terreno admin bypass");
        received(admin);
        admin.performCommand("terreno nome Outro");
        assertTrue(received(admin).getLast().contains("não é seu"));
        plugin.onDisable();
        assertEquals(List.of("CLAIM_CREATED", "BYPASS_ON", "CLAIM_RENAMED", "BYPASS_OFF"),
                query("SELECT action FROM claim_logs ORDER BY id"));
    }

    private void assertRefused(PlayerMock player, int x1, int z1, int x2, int z2, String reason) {
        received(player);
        select(player, x1, z1, x2, z2);
        String text = String.join("\n", received(player));
        assertTrue(text.contains(reason), text);
        player.performCommand("terreno cancelar");
    }
}
