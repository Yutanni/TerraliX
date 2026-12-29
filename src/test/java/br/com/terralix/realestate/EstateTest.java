package br.com.terralix.realestate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import br.com.terralix.economy.FakeEconomy;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class EstateTest extends PluginTest {

    private static final String CMD = "terreno imobiliaria ";
    private static final int HOUR = 3_600;

    private FakeEconomy economy;
    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void prepare() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        ana = player("ana");
        bia = player("bia");
        economy.set(ana.getUniqueId(), 0);
        economy.set(bia.getUniqueId(), 1000);
        createClaim(ana, 0, 0, 19, 19, "Vila");
        bia.teleport(new Location(world, 200, 5, 200));
    }

    // Passos comuns

    private void sell(String price) throws InterruptedException {
        run(ana, CMD + "vender " + price, "Vila está à venda por $" + price);
    }

    private void confirm(PlayerMock player, String command, String question, String expected) throws InterruptedException {
        assertContains(question, say(player, CMD + command));
        run(player, CMD + "confirmar", expected);
        settle();
    }

    private void buy(PlayerMock player) throws InterruptedException {
        confirm(player, "comprar 1", "Comprar Vila por", "Vila agora é seu");
    }

    private static void assertContains(String expected, String text) {
        assertTrue(text.contains(expected), "esperava \"" + expected + "\" em: " + text);
    }

    private String owner() {
        return plugin.getServer().getOfflinePlayer(UUID.fromString(
                query("SELECT owner_uuid FROM claims WHERE id = 1").getFirst())).getName();
    }

    private void assertOwner(String expected) throws InterruptedException {
        for (int i = 0; i < 20 && !expected.equals(owner()); i++) {
            settle();
        }
        assertEquals(expected, owner());
    }

    private void assertMoney(double expected, PlayerMock player) throws InterruptedException {
        for (int i = 0; i < 20 && Math.abs(expected - economy.balance(player.getUniqueId())) >= 0.01; i++) {
            settle();
        }
        assertEquals(expected, economy.balance(player.getUniqueId()), 0.01);
    }

    /** Muda o banco, como se o tempo tivesse passado, e deixa as revisões trabalharem. */
    private void change(String sql) throws Exception {
        execute(sql);
        plugin.reload();
        settle();
        server.getScheduler().performTicks(20 * 60);
        settle();
    }

    private boolean mayBuild(PlayerMock player) {
        return !cancelled(new BlockBreakEvent(world.getBlockAt(3, 5, 3), player));
    }

    // Anunciar e procurar

    @Test
    void oAnuncioGuardaOQueODonoEscreveuEApareceNaBusca() throws Exception {
        sell("500");
        run(ana, CMD + "titulo Casa do lago", "O anúncio de Casa do lago mudou");
        run(ana, CMD + "descricao Vista para a água", "mudou");
        run(ana, CMD + "categoria rural", "mudou");
        run(ana, CMD + "ponto", "mudou");

        String ad = say(bia, CMD + "ver 1");
        assertContains("Casa do lago (Rural)", ad);
        assertContains("Vista para a água", ad);
        assertContains("$500", ad);
        assertContains("400 blocos (20×20)", ad);
        assertContains("Casa do lago", say(bia, CMD + "buscar preco:..500 tamanho:400.. categoria:rural texto:lago dono:ana"));
        assertContains("À venda: 0", say(bia, CMD + "buscar preco:501.."));
        assertContains("À venda: 0", say(bia, CMD + "buscar categoria:premium"));
        assertContains("Não entendi a busca", say(bia, CMD + "buscar preco:caro"));
        assertContains("Não entendi a busca", say(bia, CMD + "buscar perto:longe"));
        assertContains("Escolha uma destas categorias", say(ana, CMD + "categoria castelo"));

        plugin.reload();
        settle();
        assertContains("Casa do lago (Rural)", say(bia, CMD + "ver 1"));
        run(ana, CMD + "retirar", "saiu da imobiliária");
        assertContains("não está à venda", say(bia, CMD + "ver 1"));
        assertEquals(List.of(), query("SELECT * FROM property_viewpoints"));
    }

    @Test
    void soODonoAnunciaENuncaUmTerrenoComInquilino() throws Exception {
        bia.teleport(ana.getLocation());
        assertContains("Só o dono do terreno", say(bia, CMD + "vender 10"));
        assertContains("precisa ser maior que zero", say(ana, CMD + "vender 0"));
        run(ana, CMD + "alugar 10 diario", "está para alugar por $10");
        run(bia, "terreno aluguel alugar", "Alugar Vila/Inteiro");
        run(bia, "terreno aluguel alugar confirmar", "Você alugou Vila/Inteiro");

        assertContains("tem inquilinos", say(ana, CMD + "vender 10"));
    }

    @Test
    void destaqueAparecePrimeiroECusta() throws Exception {
        createClaim(ana, 100, 0, 109, 9, "Sítio");
        run(ana, CMD + "vender 5", "Sítio está à venda");
        ana.teleport(block(0, 0).getLocation());
        sell("500");
        assertTrue(say(bia, CMD + "buscar ordem:preco").indexOf("Sítio") < say(bia, CMD + "buscar ordem:preco").indexOf("Vila"));
        assertFalse(say(ana, CMD + "destacar").contains("Pagar $500"));
        economy.set(ana.getUniqueId(), 600);

        confirm(ana, "destacar", "Pagar $500 para deixar Vila em destaque", "aparece antes dos outros até");

        assertMoney(100, ana);
        String list = say(bia, CMD + "buscar ordem:preco");
        assertTrue(list.indexOf("★ Vila") < list.indexOf("Sítio"), list);
        assertTrue(list.contains("★ Vila"), list);
    }

    // Comprar

    @Test
    void umErroDepoisDaVendaGravadaNaoDevolveODinheiro() throws Exception {
        sell("500");
        assertContains("Comprar Vila por", say(bia, CMD + "comprar 1"));
        bia.performCommand(CMD + "confirmar");
        // O dinheiro já saiu, e avisar as duas partes vai falhar.
        economy.speechless = true;
        settle();
        economy.speechless = false;
        assertOwner("bia");
        assertMoney(500, bia);
        assertMoney(500, ana);
    }

    @Test
    void comprarPassaOTerrenoEODinheiro() throws Exception {
        configure("imobiliaria.imposto-de-venda-porcento", 10);
        ana.teleport(block(0, 0).getLocation());
        PlayerMock member = join(ana, "construtor");
        run(ana, "terreno boasvindas Oi", "Oi");
        sell("500");
        assertTrue(mayBuild(member));

        buy(bia);

        assertOwner("bia");
        assertMoney(500, bia);
        assertMoney(450, ana);
        assertFalse(mayBuild(ana));
        assertFalse(mayBuild(member));
        assertTrue(mayBuild(bia));
        assertEquals(List.of(), query("SELECT * FROM property_listings"));
        assertContains("Vila", say(ana, CMD + "historico"));
        assertContains("+$500", say(ana, CMD + "historico"));
        assertContains("-$500", say(bia, CMD + "historico"));
        assertContains("não faz parte", say(member, CMD + "contrato 1"));
        bia.teleport(block(0, 0).getLocation());
        assertContains("$500 ($1 por bloco)", say(bia, CMD + "valorizacao"));
        assertContains("1 venda(s), $500", say(bia, CMD + "mercado"));
    }

    @Test
    void aCompraEConferidaDeNovoAoConfirmar() throws Exception {
        sell("500");
        assertContains("Comprar Vila", say(bia, CMD + "comprar 1"));
        run(ana, CMD + "vender 900", "agora custa $900");
        assertContains("mudou desde que você viu", say(bia, CMD + "confirmar"));
        assertContains("Não há nada para confirmar", say(bia, CMD + "confirmar"));
        assertContains("O dono não pode", say(ana, CMD + "comprar 1"));
        economy.set(bia.getUniqueId(), 899);
        assertFalse(say(bia, CMD + "comprar 1").contains("Comprar Vila"));
        assertOwner("ana");
    }

    @Test
    void osLimitesDeQuemCompraValem() throws Exception {
        configure("terrenos.limites.quantidade", 1);
        ana.teleport(block(0, 0).getLocation());
        sell("10");
        createClaim(bia, 200, 200, 209, 209, "Outro");

        assertContains("já tem o máximo de terrenos", say(bia, CMD + "comprar 1"));
    }

    @Test
    void oServidorVendeSemReceber() throws Exception {
        ana.setOp(true);
        sell("500");
        run(ana, CMD + "servidor sim", "mudou");
        assertContains("de Servidor", say(bia, CMD + "ver 1"));

        buy(bia);

        assertMoney(500, bia);
        assertMoney(0, ana);
        assertOwner("bia");
    }

    // Propostas

    @Test
    void umaPropostaPodeTerRespostaDosDoisLados() throws Exception {
        sell("500");
        run(ana, CMD + "negociar nao", "mudou");
        assertContains("não aceita propostas", say(bia, CMD + "proposta 1 300"));
        run(ana, CMD + "negociar sim", "mudou");
        run(bia, CMD + "proposta 1 300", "Você ofereceu $300 por Vila");
        receivedUntil(ana, "bia oferece $300 por Vila");
        assertContains("já tem uma proposta", say(bia, CMD + "proposta 1 350"));
        assertContains("é a vez de o outro", say(bia, CMD + "aceitar 1"));
        run(ana, CMD + "contraproposta 1 400", "Você respondeu com $400");
        receivedUntil(bia, "o outro lado quer $400");
        assertContains("é a vez de o outro", say(ana, CMD + "aceitar 1"));

        confirm(bia, "aceitar 1", "Comprar Vila por $400", "Vila agora é seu");

        assertOwner("bia");
        assertMoney(600, bia);
        assertMoney(400, ana);
        assertEquals(List.of("ACCEPTED"), query("SELECT status FROM property_proposals"));
    }

    @Test
    void semDinheiroAPropostaContinuaAberta() throws Exception {
        sell("500");
        run(ana, CMD + "negociar sim", "mudou");
        run(bia, CMD + "proposta 1 300", "Você ofereceu");
        economy.set(bia.getUniqueId(), 10);
        assertContains("não tem esse dinheiro", say(ana, CMD + "aceitar 1"));
        receivedUntil(bia, "mas você não tem o dinheiro");
        assertContains("esperando a resposta", say(bia, CMD + "propostas"));

        run(ana, CMD + "recusar 1", "Você recusou a proposta de bia");
        receivedUntil(bia, "foi recusada");
        assertContains("não existe mais", say(bia, CMD + "recusar 1"));
    }

    @Test
    void propostasVencemEAcabamQuandoOTerrenoEVendido() throws Exception {
        PlayerMock caio = player("caio");
        economy.set(caio.getUniqueId(), 1000);
        sell("500");
        run(ana, CMD + "negociar sim", "mudou");
        run(bia, CMD + "proposta 1 300", "Você ofereceu");
        change("UPDATE property_proposals SET expires_at = 1");
        receivedUntil(bia, "Ninguém respondeu");
        run(bia, CMD + "proposta 1 310", "Você ofereceu");

        buy(caio);

        receivedUntil(bia, "foi vendido para outra pessoa");
        assertEquals(List.of("EXPIRED", "CANCELLED"), query("SELECT status FROM property_proposals ORDER BY id"));
    }

    // Leilões

    @Test
    void oLeilaoGuardaOLanceEVendeNoFim() throws Exception {
        PlayerMock caio = player("caio");
        economy.set(caio.getUniqueId(), 1000);
        assertContains("Um leilão dura de", say(ana, CMD + "leilao criar 100 1m"));
        confirm(ana, "leilao criar 100 1d 10", "Leiloar Vila por 1 d", "O leilão de Vila começou");
        receivedUntil(bia, "Leilão de Vila, com lance inicial de $100");
        assertContains("em leilão ou tem parcelas", say(ana, "terreno abandonar"));
        assertContains("está em leilão", say(bia, CMD + "comprar 1"));
        assertContains("pelo menos $100", say(bia, CMD + "lance 1 99"));

        confirm(bia, "lance 1 100 300", "Dar um lance de $100 em Vila", "está na frente, com $100");
        assertMoney(700, bia);
        confirm(caio, "lance 1 200", "Dar um lance de $200", "cobriu o seu lance em Vila, que agora está em $210");
        assertMoney(1000, caio);
        confirm(caio, "lance 1 220 500", "Dar um lance de $220", "está na frente, com $310");
        assertMoney(1000, bia);
        assertMoney(500, caio);
        receivedUntil(bia, "Seu lance em Vila foi superado");
        assertContains("já tem lances", say(ana, CMD + "leilao cancelar"));
        assertContains("Você está na frente", say(caio, CMD + "ver 1"));
        run(bia, CMD + "lances 1", "caio $310");

        change("UPDATE property_auctions SET ends_at = 1");

        assertOwner("caio");
        assertMoney(310, ana);
        assertMoney(690, caio);
        receivedUntil(caio, "Você ganhou o leilão de Vila por $310");
        assertEquals(List.of(), query("SELECT * FROM property_listings"));
    }

    @Test
    void abaixoDoPrecoMinimoNadaEVendido() throws Exception {
        confirm(ana, "leilao criar 100 1d 10 500", "preço mínimo $500", "começou");
        confirm(bia, "lance 1 100 300", "Dar um lance", "está na frente");
        assertContains("ainda não foi atingido", say(bia, CMD + "ver 1"));

        change("UPDATE property_auctions SET ends_at = 1");

        assertOwner("ana");
        assertMoney(1000, bia);
        assertFalse(say(ana, "terreno abandonar").contains("em leilão"));
    }

    @Test
    void aAdministracaoCancelaUmLeilaoEDevolveOLance() throws Exception {
        PlayerMock admin = admin();
        settle();
        confirm(ana, "leilao criar 100 1d", "Leiloar", "começou");
        confirm(bia, "lance 1 100", "Dar um lance", "está na frente");

        run(admin, CMD + "remover 1", "saiu da imobiliária");

        assertMoney(1000, bia);
        receivedUntil(bia, "foi cancelado");
        assertContains("não está à venda", say(bia, CMD + "ver 1"));
    }

    @Test
    void tirarOTerrenoDoDonoDevolveOLance() throws Exception {
        PlayerMock admin = admin();
        settle();
        confirm(ana, "leilao criar 100 1d", "Leiloar", "começou");
        confirm(bia, "lance 1 100", "Dar um lance", "está na frente");

        say(admin, "terreno admin deletar 1");
        admin.performCommand("terreno admin deletar confirmar");
        settle();

        assertMoney(1000, bia);
    }

    // Parcelas

    private void finance() throws Exception {
        sell("1000");
        assertContains("não é vendido em parcelas", say(bia, CMD + "comprar 1 parcelado"));
        assertContains("A entrada vai de 20%", say(ana, CMD + "parcelar 10 4 7"));
        run(ana, CMD + "parcelar 20 4 7 10", "mudou");
        assertContains("$200 de entrada e 4 parcela(s) de $220 a cada 7 dia(s). Total: $1080", say(bia, CMD + "ver 1"));
        confirm(bia, "comprar 1 parcelado", "com $200 agora e 4 parcela(s) de $220", "Faltam 4 parcela(s) de $220");
        assertOwner("bia");
        assertMoney(800, bia);
        assertMoney(200, ana);
        bia.teleport(block(0, 0).getLocation());
    }

    @Test
    void asParcelasSaoCobradasSozinhasEDaoParaQuitar() throws Exception {
        finance();
        assertContains("em leilão ou tem parcelas", say(bia, "terreno abandonar"));
        assertContains("em leilão ou tem parcelas", say(bia, CMD + "vender 10"));

        change("UPDATE property_financings SET due_at = 1");
        receivedUntil(bia, "Você pagou a parcela 1/4 de Vila");
        assertMoney(580, bia);
        assertMoney(420, ana);
        run(bia, CMD + "pagar 1", "Parcela de Vila paga. Faltam $440");
        economy.set(bia.getUniqueId(), 440);
        assertContains("2/4 pagas", say(ana, CMD + "parcelas"));

        run(bia, CMD + "quitar 1", "Vila está quitado");

        assertMoney(0, bia);
        assertMoney(1080, ana);
        run(bia, CMD + "vender 10", "Vila está à venda");
    }

    @Test
    void quemNaoPagaPerdeOTerrenoMasNaoOsItens() throws Exception {
        finance();
        economy.set(bia.getUniqueId(), 0);
        Inventory chest = ((TestPlugin) plugin).containers.place(world.getBlockAt(5, 5, 5));
        chest.addItem(new ItemStack(Material.DIAMOND, 3));
        change("UPDATE property_financings SET due_at = 1");
        receivedUntil(bia, "Faltou dinheiro para a parcela de Vila");
        receivedUntil(ana, "bia atrasou uma parcela");
        assertOwner("bia");

        change("UPDATE property_financings SET late_seconds = " + 72 * HOUR);

        receivedUntil(bia, "Vila voltou para quem vendeu");
        assertOwner("ana");
        assertMoney(200, ana);
        assertTrue(chest.isEmpty());
        run(bia, "terreno aluguel buscar", "Você pegou tudo");
        assertTrue(bia.getInventory().contains(Material.DIAMOND, 3));
        assertFalse(mayBuild(bia));
        assertEquals(List.of("DEFAULTED"), query("SELECT status FROM property_financings"));
    }

    // Visita guiada

    @Test
    void aVisitaMostraSemDeixarMexerEVolta() throws Exception {
        run(ana, "terreno acesso publico", "úblico");
        sell("500");
        ana.teleport(new Location(world, 10, 5, 10));
        run(ana, CMD + "ponto", "mudou");
        received(bia);
        bia.performCommand(CMD + "visitar 1");
        server.getScheduler().performTicks(100);
        receivedUntil(bia, "Você está visitando Vila");
        assertEquals(10, bia.getLocation().getBlockX());
        assertFalse(mayBuild(bia));
        world.getBlockAt(12, 5, 12).setType(Material.CHEST);
        assertEquals(Event.Result.DENY, click(bia, Action.RIGHT_CLICK_BLOCK, world.getBlockAt(12, 5, 12)).useInteractedBlock());
        world.getBlockAt(12, 5, 12).setType(Material.OAK_DOOR);
        assertTrue(click(bia, Action.RIGHT_CLICK_BLOCK, world.getBlockAt(12, 5, 12)).useInteractedBlock() != Event.Result.DENY);

        run(bia, CMD + "voltar", "A visita acabou");

        assertEquals(200, bia.getLocation().getBlockX());
        assertContains("não está em uma visita", say(bia, CMD + "voltar"));
        assertEquals(List.of(), query("SELECT * FROM property_visits"));
    }

    @Test
    void aVisitaAcabaSozinhaEQuemSaiuVoltaAoEntrar() throws Exception {
        configure("imobiliaria.visita-segundos", 10);
        sell("500");
        ana.teleport(new Location(world, 10, 5, 10));
        run(ana, CMD + "ponto", "mudou");
        bia.performCommand(CMD + "visitar 1");
        server.getScheduler().performTicks(100);
        receivedUntil(bia, "Você está visitando Vila");

        bia.disconnect();
        settle();
        bia.reconnect();
        settle();
        server.getScheduler().performTicks(20);
        settle();

        assertEquals(200, bia.getLocation().getBlockX());
        assertEquals(List.of(), query("SELECT * FROM property_visits"));
    }

    // Favoritos, avaliação e impostos

    @Test
    void favoritosAvisamQuandoOPrecoBaixa() throws Exception {
        sell("500");
        run(bia, CMD + "favoritar 1", "está nos seus favoritos");
        assertContains("Seus favoritos: 1", say(bia, CMD + "favoritos"));
        run(ana, CMD + "vender 600", "agora custa");
        run(ana, CMD + "vender 400", "agora custa");
        receivedUntil(bia, "baixou de $600 para $400");
        run(bia, CMD + "favoritar 1", "saiu dos seus favoritos");
        assertContains("Seus favoritos: 0", say(bia, CMD + "favoritos"));
    }

    @Test
    void aEstimativaConsideraTamanhoELugar() {
        String text = say(ana, CMD + "avaliacao");
        assertContains("Estimativa de Vila: $5", text);
        assertContains("Área (■ 400 blocos): $4000", text);
    }

    @Test
    void oImpostoSoImpedeDeAnunciar() throws Exception {
        assertContains("não cobra imposto", say(ana, CMD + "impostos"));
        configure("imobiliaria.imposto-de-propriedade.isento-blocos", 100);
        configure("imobiliaria.imposto-de-propriedade.por-bloco", 1);
        server.getScheduler().performTicks(20 * 60);
        settle();
        change("UPDATE property_taxes SET next_at = 1");
        receivedUntil(ana, "Faltou dinheiro para o imposto de $300");
        ana.teleport(block(0, 0).getLocation());
        assertContains("$300 de imposto em atraso", say(ana, CMD + "vender 10"));
        assertOwner("ana");
        economy.set(ana.getUniqueId(), 300);

        run(ana, CMD + "impostos pagar", "não deve mais nada");

        assertMoney(0, ana);
        run(ana, CMD + "vender 10", "à venda");
    }

    // O módulo

    @Test
    void desligadaAImobiliariaNaoRespondeEOResto() throws Exception {
        sell("500");
        configure("modulos.imobiliaria", false);
        assertContains("está desativada", say(bia, CMD + "listar"));
        assertContains("Vila", say(ana, "terreno listar"));
        configure("modulos.imobiliaria", true);
        assertContains("À venda: 1", say(bia, CMD + "listar"));
    }
}
