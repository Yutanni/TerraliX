package br.com.terralix.economy.rental;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import br.com.terralix.economy.FakeEconomy;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class RentalTest extends PluginTest {

    private static final int DAY = 86_400;

    private FakeEconomy economy;
    private PlayerMock ana;
    private PlayerMock bia;

    @BeforeEach
    void prepare() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        ana = player("ana");
        bia = player("bia");
        economy.set(bia.getUniqueId(), 1000);
        createClaim(ana, 0, 0, 19, 19, "Vila");
        ana.performCommand("terreno sub criar Loja");
        select(ana, 2, 2, 6, 6);
        receivedUntil(ana, "Subterreno Loja criado");
        ana.teleport(new Location(world, 3, 6, 3));
        bia.teleport(new Location(world, 3, 6, 3));
    }

    // O que cada um pode fazer

    private boolean mayBuild(PlayerMock player) {
        return !cancelled(new BlockBreakEvent(world.getBlockAt(3, 5, 3), player));
    }

    private boolean mayOpen(PlayerMock player, Material material) {
        Block block = world.getBlockAt(5, 5, 5);
        Material before = block.getType();
        block.setType(material);
        boolean allowed = click(player, Action.RIGHT_CLICK_BLOCK, block).useInteractedBlock() != Event.Result.DENY;
        block.setType(before);
        return allowed;
    }

    // Passos comuns

    private void rent(String offer) throws InterruptedException {
        run(ana, "terreno aluguel oferecer " + offer, "Loja está para alugar por");
        accept("alugar");
    }

    private void accept(String command) throws InterruptedException {
        assertTrue(say(bia, "terreno aluguel " + command).contains("Alugar Vila/Loja"));
        run(bia, "terreno aluguel alugar confirmar", "Você alugou Vila/Loja");
        settle();
    }

    private void close(PlayerMock player) throws InterruptedException {
        say(player, "terreno aluguel cancelar");
        run(player, "terreno aluguel cancelar confirmar", "terminou");
        settle();
    }

    private void deliver() throws InterruptedException {
        assertTrue(say(bia, "terreno aluguel entregar").contains("Já retirou tudo"));
        run(bia, "terreno aluguel entregar confirmar", "Você entregou Vila/Loja");
        settle();
    }

    /** Muda o contrato no banco, como se o tempo tivesse passado, e deixa a revisão trabalhar. */
    private void change(String columns) throws Exception {
        execute("UPDATE rental_contracts SET " + columns);
        plugin.reload();
        settle();
        review();
    }

    private void review() throws InterruptedException {
        server.getScheduler().performTicks(20 * 60);
        settle();
    }

    private void expire() throws Exception {
        change("ends_at = CASE WHEN ends_at IS NULL THEN NULL ELSE ends_at - paid_until + "
                + (System.currentTimeMillis() - 1000) + " END, paid_until = " + (System.currentTimeMillis() - 1000));
    }

    /** O contrato já está atrasado há {@code seconds} segundos. */
    private void late(long seconds) throws Exception {
        change("clock_seconds = " + seconds + ", paid_until = " + (System.currentTimeMillis() - seconds * 1000));
    }

    private String status() {
        return query("SELECT status FROM rental_contracts ORDER BY id DESC").getFirst();
    }

    /** O banco pode demorar em um computador ocupado, então espera um pouco antes de reclamar. */
    private void assertStatus(String expected) throws InterruptedException {
        for (int i = 0; i < 20 && !status().equals(expected); i++) {
            settle();
        }
        assertEquals(expected, status());
    }

    private void assertMoney(double expected, PlayerMock player) throws InterruptedException {
        for (int i = 0; i < 20 && Math.abs(expected - economy.balance(player.getUniqueId())) >= 0.01; i++) {
            settle();
        }
        assertEquals(expected, economy.balance(player.getUniqueId()), 0.01);
    }

    // Contrato

    @Test
    void inquilinoPagaEGanhaAcessoAoLugar() throws Exception {
        assertFalse(mayBuild(bia));
        run(ana, "terreno aluguel oferecer 100 semanal", "para alugar por $100 a cada 7 d");
        assertTrue(say(bia, "terreno aluguel listar").contains("Vila/Loja de ana"));
        String terms = say(bia, "terreno aluguel alugar");
        assertTrue(terms.contains("Aluguel: $100 a cada 7 d") && terms.contains("tempo indeterminado"), terms);
        run(bia, "terreno aluguel alugar confirmar", "Você alugou Vila/Loja");
        receivedUntil(bia, "Conquista desbloqueada: Inquilino");

        assertMoney(900, bia);
        assertMoney(100, ana);
        assertTrue(mayBuild(bia));
        assertTrue(String.join("", received(ana)).contains("bia alugou Vila/Loja"));
        assertTrue(say(bia, "terreno aluguel").contains("ativo, próxima cobrança de $100 em 7 d"));
        assertTrue(say(bia, "terreno aluguel listar").contains("para alugar: 0"));
    }

    @Test
    void contratoGuardaAsCondicoesDoDiaEmQueFoiAceito() throws Exception {
        run(ana, "terreno aluguel regras Sem barulho <red>à noite", "condições de Loja mudaram");
        run(ana, "terreno aluguel permissao animais nao", "mudaram");
        rent("100 semanal 4 250");
        assertMoney(650, bia);
        assertMoney(100, ana);
        assertTrue(say(ana, "terreno aluguel oferecer 900 mensal").isEmpty());
        receivedUntil(ana, "O contrato em andamento não muda");

        String contract = say(bia, "terreno aluguel contrato");
        for (String line : List.of("$100 a cada 7 d", "4 cobrança(s), 28 d ao todo", "Caução: $250", "Sem barulho <red>à noite",
                "Alugado por bia")) {
            assertTrue(contract.contains(line), line + " em " + contract);
        }
        assertTrue(say(ana, "terreno aluguel contrato").contains("$100 a cada 7 d"));
        PlayerMock caio = player("caio");
        caio.teleport(bia.getLocation());
        assertTrue(say(caio, "terreno aluguel contrato").contains("não é seu"));
    }

    @Test
    void valoresForaDosLimitesSaoRecusados() throws Exception {
        assertTrue(say(ana, "terreno aluguel oferecer 100 5m").contains("de 1 h a 90 d"));
        assertTrue(say(ana, "terreno aluguel oferecer 100 semanal 53").contains("de 1 a 52 cobranças"));
        assertTrue(say(ana, "terreno aluguel oferecer 100 semanal 4 301").contains("até $300"));
        configure("aluguel.tempo-indeterminado", false);
        assertTrue(say(ana, "terreno aluguel oferecer 100 semanal sempre").contains("de 1 a 52 cobranças."));
        rent("100 semanal");
        assertTrue(say(bia, "terreno aluguel contrato").contains("1 cobrança(s)"));
    }

    @Test
    void trocaDePrecoInvalidaAConfirmacao() throws Exception {
        run(ana, "terreno aluguel oferecer 100 7d", "para alugar");
        say(bia, "terreno aluguel alugar");
        run(ana, "terreno aluguel oferecer 900 7d", "para alugar");
        assertTrue(say(bia, "terreno aluguel alugar confirmar").contains("Não há nada para confirmar"));
        assertTrue(say(ana, "terreno aluguel alugar").contains("já é seu"));
    }

    @Test
    void lugarAlugadoNaoMudaNemSome() throws Exception {
        rent("100 7d");
        for (String command : new String[] {"terreno sub deletar", "terreno sub altura 0 9", "terreno sub restrito nao",
                "terreno sub autorizar ana2", "terreno sub permissao jogador bia tudo negar"}) {
            String answer = say(ana, command);
            assertTrue(answer.contains("está alugado") || answer.contains("Ninguém chamado"), command + ": " + answer);
        }
        assertTrue(say(ana, "terreno deletar").contains("tem inquilinos"));
        assertTrue(say(ana, "terreno abandonar").contains("tem inquilinos"));
        assertTrue(say(ana, "terreno bloquear bia").contains("aluga um lugar"));
        assertTrue(mayBuild(bia));
    }

    // Proposta

    @Test
    void propostaEsperaARespostaDeUmJogador() throws Exception {
        PlayerMock caio = player("caio");
        caio.teleport(bia.getLocation());
        run(ana, "terreno aluguel propor bia 100 semanal 4 50", "enviada para bia, que tem 2 d");
        assertTrue(String.join("", received(bia)).contains("ana oferece Vila/Loja a você por $100"));
        assertTrue(say(caio, "terreno aluguel alugar").contains("não está para alugar"));
        assertTrue(say(bia, "terreno aluguel").contains("ana oferece Vila/Loja"));

        bia.teleport(new Location(world, 100, 6, 100));
        accept("aceitar");
        assertMoney(850, bia);
        assertEquals(List.of("ACTIVE"), query("SELECT status FROM rental_contracts"));
    }

    @Test
    void propostaRecusadaOuEsquecidaEhCancelada() throws Exception {
        run(ana, "terreno aluguel propor bia 100 semanal", "enviada para bia");
        run(bia, "terreno aluguel recusar", "Você recusou a proposta");
        assertTrue(String.join("", received(ana)).contains("bia recusou"));
        assertTrue(say(bia, "terreno aluguel aceitar").contains("não tem uma proposta"));

        run(ana, "terreno aluguel propor bia 100 semanal", "enviada para bia");
        change("created_at = 1");
        assertTrue(String.join("", received(ana)).contains("bia não respondeu"));
        assertEquals(List.of("CANCELLED", "CANCELLED"), query("SELECT status FROM rental_contracts"));
        assertMoney(1000, bia);
    }

    // Cobrança

    @Test
    void cobraSozinhoEmCadaVencimento() throws Exception {
        rent("100 7d");
        expire();
        assertMoney(800, bia);
        assertMoney(200, ana);
        assertStatus("ACTIVE");
        assertTrue(mayBuild(bia));
        assertTrue(String.join("", received(bia)).contains("Você pagou $100 pelo aluguel"));
        review();
        assertMoney(800, bia);
    }

    @Test
    void servidorDesligadoPorSemanasNaoCobraTudoDeUmaVez() throws Exception {
        rent("100 7d");
        change("paid_until = 1");
        review();
        review();
        assertMoney(800, bia);
    }

    @Test
    void pagaAdiantadoAteOLimite() throws Exception {
        rent("100 7d");
        run(bia, "terreno aluguel pagar", "Você pagou $100");
        run(bia, "terreno aluguel renovar", "Você pagou $100");
        assertTrue(say(bia, "terreno aluguel pagar").contains("até 3 cobranças"));
        assertMoney(700, bia);
        run(bia, "terreno aluguel pagamentos", "cobrança de Vila/Loja");
    }

    @Test
    void contratoComFimAcabaOuContinuaSozinho() throws Exception {
        rent("100 7d 2 50");
        expire();
        assertMoney(750, bia);
        run(bia, "terreno aluguel automatico sim", "continua sozinho");
        expire();
        assertMoney(650, bia);
        expire();
        assertMoney(550, bia);
        run(bia, "terreno aluguel automatico nao", "acaba no fim");
        expire();
        assertStatus("CLOSING");
        String told = String.join("", received(bia));
        assertTrue(told.contains("Seu contrato em Vila/Loja acabou") && told.contains("3 d para retirar"), told);
        assertMoney(600, bia);
        deliver();
        assertStatus("COMPLETED");
    }

    @Test
    void semOfertaOContratoAcabaNoVencimento() throws Exception {
        rent("100 7d");
        run(ana, "terreno aluguel retirar", "não está mais para alugar");
        assertTrue(String.join("", received(bia)).contains("O dono não vai renovar"));
        assertTrue(say(bia, "terreno aluguel pagar").contains("não vai renovar"));
        assertTrue(say(bia, "terreno aluguel").contains("acaba em"));
        expire();
        assertStatus("CLOSING");
        assertMoney(900, bia);
    }

    // Atraso

    @Test
    void quemPagaAtrasadoVoltaAFicarEmDia() throws Exception {
        rent("100 7d");
        economy.set(bia.getUniqueId(), 0);
        expire();
        assertStatus("PAYMENT_DUE");
        assertTrue(mayBuild(bia));
        assertTrue(String.join("", received(bia)).contains("Pague em até 3 d"));

        long due = Long.parseLong(query("SELECT paid_until FROM rental_contracts").getFirst());
        economy.set(bia.getUniqueId(), 100);
        run(bia, "terreno aluguel pagar", "Você pagou $100");
        assertStatus("ACTIVE");
        assertEquals(due + 7L * DAY * 1000, Long.parseLong(query("SELECT paid_until FROM rental_contracts").getFirst()));
    }

    @Test
    void tentaCobrarDeNovoACadaHora() throws Exception {
        rent("100 7d");
        economy.set(bia.getUniqueId(), 0);
        expire();
        economy.set(bia.getUniqueId(), 100);
        review();
        assertStatus("PAYMENT_DUE");
        late(3600 - 60);
        assertStatus("ACTIVE");
        assertMoney(0, bia);
        assertMoney(200, ana);
    }

    @Test
    void inadimplenciaTemMultaESuspendeAConstrucao() throws Exception {
        PlayerMock caio = player("caio");
        rent("100 7d");
        run(bia, "terreno aluguel autorizar caio", "caio pode fazer");
        economy.set(bia.getUniqueId(), 0);
        expire();
        late(DAY - 60);
        assertStatus("DEFAULTED");
        assertFalse(mayBuild(bia));
        assertFalse(mayBuild(caio));
        assertTrue(mayOpen(bia, Material.CHEST));
        assertTrue(String.join("", received(bia)).contains("Com a multa de $10, você deve $110"));

        economy.set(bia.getUniqueId(), 110);
        run(bia, "terreno aluguel pagar", "Você pagou $110");
        settle();
        assertTrue(mayBuild(bia));
        assertMoney(210, ana);
        assertEquals(List.of("10.0"), query("SELECT amount FROM rental_payments WHERE kind = 'FINE'"));
    }

    @Test
    void faltaDePagamentoDescontaSoOTempoUsadoEAMulta() throws Exception {
        economy.set(bia.getUniqueId(), 9000);
        rent("3000 semanal sempre 6000");
        assertMoney(0, bia);
        expire();
        late(DAY - 60);
        late(3 * DAY - 60);
        assertStatus("CLOSING");
        assertMoney(4414.29, bia);
        assertMoney(3000 + 1285.71 + 300, ana);
        assertFalse(mayBuild(bia));
        assertTrue(mayOpen(bia, Material.CHEST));
        assertFalse(mayOpen(ana, Material.CHEST));
        deliver();
        assertStatus("CANCELLED");
    }

    @Test
    void aluguelDiarioTemUmDiaDeToleranciaSemMulta() throws Exception {
        rent("100 diario sempre 200");
        economy.set(bia.getUniqueId(), 0);
        expire();
        late(DAY - 60);
        assertStatus("CLOSING");
        assertMoney(100, bia);
        assertMoney(200, ana);
    }

    @Test
    void cadaConsequenciaDoAtrasoPodeSerDesligada() throws Exception {
        configure("aluguel.atraso.multa-porcento", 0);
        configure("aluguel.atraso.suspender-construcao", false);
        configure("aluguel.atraso.encerrar", false);
        rent("100 7d");
        economy.set(bia.getUniqueId(), 0);
        expire();
        late(5 * DAY);
        assertStatus("DEFAULTED");
        assertTrue(mayBuild(bia));
        assertTrue(say(bia, "terreno aluguel").contains("deve $100"));
    }

    @Test
    void semEconomiaOAtrasoNaoConta() throws Exception {
        rent("100 7d");
        economy.available = false;
        expire();
        assertStatus("ACTIVE");
        economy.available = true;
        economy.set(bia.getUniqueId(), 0);
        review();
        economy.available = false;
        late(3 * DAY);
        assertStatus("PAYMENT_DUE");
        assertEquals(List.of(String.valueOf(3 * DAY)), query("SELECT clock_seconds FROM rental_contracts"));
    }

    // Permissões

    @Test
    void nemODonoNemOsAdministradoresMexemNoQueEhDoInquilino() throws Exception {
        PlayerMock admin = join(ana, "administrador");
        assertTrue(mayOpen(admin, Material.CHEST));
        rent("100 7d");
        for (PlayerMock player : List.of(ana, admin)) {
            assertFalse(mayOpen(player, Material.CHEST));
            assertFalse(mayBuild(player));
            assertTrue(mayOpen(player, Material.OAK_DOOR));
        }
        close(bia);
        assertFalse(mayOpen(ana, Material.CHEST));
        deliver();
        assertTrue(mayOpen(ana, Material.CHEST));
        assertTrue(mayBuild(ana));
        assertFalse(mayOpen(bia, Material.CHEST));
    }

    @Test
    void donoEscolheAsPermissoesESoAumentaDurante() throws Exception {
        run(ana, "terreno aluguel permissao tudo nao", "mudaram");
        run(ana, "terreno aluguel permissao baus sim", "mudaram");
        assertTrue(say(ana, "terreno aluguel permissao voar sim").contains("Escolha uma destas"));
        rent("100 7d");
        assertTrue(mayOpen(bia, Material.CHEST));
        assertFalse(mayBuild(bia));
        assertTrue(say(ana, "terreno aluguel permissao baus nao").contains("mas não tirar"));
        run(ana, "terreno aluguel permissao quebrar sim", "pode fazer mais");
        assertTrue(mayBuild(bia));
        plugin.reload();
        assertTrue(mayBuild(bia));
    }

    @Test
    void inquilinoDivideOLugarPorUmTempo() throws Exception {
        PlayerMock caio = player("caio");
        rent("100 7d");
        run(bia, "terreno aluguel autorizar caio", "até o fim do contrato");
        plugin.reload();
        review();
        assertTrue(mayBuild(caio));
        run(bia, "terreno aluguel desautorizar caio", "não tem mais acesso");
        assertFalse(mayBuild(caio));
        assertTrue(say(ana, "terreno aluguel autorizar caio").contains("não é seu"));

        assertTrue(say(bia, "terreno aluguel autorizar caio 5s").contains("30m, 2h ou 7d"));
        run(bia, "terreno aluguel autorizar caio 2h", "por 2 h");
        assertTrue(say(bia, "terreno aluguel contrato").contains("caio (2 h)"));
        review();
        assertTrue(mayBuild(caio));
        execute("UPDATE rental_guests SET expires_at = 1");
        plugin.reload();
        review();
        assertFalse(mayBuild(caio));
        assertTrue(mayBuild(bia));
    }

    @Test
    void donoPodeProibirDeDividir() throws Exception {
        player("caio");
        run(ana, "terreno aluguel dividir nao", "mudaram");
        rent("100 7d");
        assertTrue(say(bia, "terreno aluguel autorizar caio").contains("só você pode usar"));
    }

    // O fim

    @Test
    void donoCancelaEDevolveOTempoQueSobrou() throws Exception {
        rent("100 7d sempre 200");
        assertMoney(700, bia);
        economy.set(ana.getUniqueId(), 10);
        String question = say(ana, "terreno aluguel cancelar");
        assertTrue(question.contains("O dono devolve $99") && question.contains("$200 da caução"), question);
        run(ana, "terreno aluguel cancelar confirmar", "não tem o dinheiro");
        assertTrue(mayBuild(bia));

        economy.set(ana.getUniqueId(), 100);
        close(ana);
        assertFalse(mayBuild(bia));
        assertMoney(999.99, bia);
        assertTrue(say(ana, "terreno aluguel cancelar").contains("Falta só a retirada"));
        assertTrue(say(ana, "terreno deletar").contains("tem inquilinos"));
    }

    @Test
    void quemSaiAntesPerdeOAluguelENaoACaucao() throws Exception {
        rent("100 7d sempre 200");
        close(bia);
        assertMoney(900, bia);
        assertMoney(100, ana);
        assertStatus("CLOSING");
        change("clock_seconds = " + (3 * DAY - 60));
        assertStatus("CANCELLED");
        assertTrue(String.join("", received(ana)).contains("Vila/Loja está livre"));
        assertEquals(List.of(), query("SELECT * FROM pending_payouts"));
    }

    @Test
    void oQueSobraNosBausVaiParaOGuardaVolumes() throws Exception {
        Inventory chest = ((TestPlugin) plugin).containers.place(world.getBlockAt(4, 5, 4));
        chest.addItem(new ItemStack(Material.DIRT, 3));
        run(ana, "terreno aluguel oferecer 100 7d", "para alugar");
        say(bia, "terreno aluguel alugar");
        run(bia, "terreno aluguel alugar confirmar", "Há itens em 4, 5, 4");
        assertMoney(1000, bia);

        chest.clear();
        accept("alugar");
        chest.addItem(new ItemStack(Material.DIAMOND, 40), new ItemStack(Material.STICK, 5));
        close(bia);
        assertEquals(40, chest.getItem(0).getAmount());
        deliver();
        assertTrue(chest.isEmpty());
        assertTrue(say(bia, "terreno aluguel").contains("Há 2 pilhas"));

        plugin.reload();
        PlayerInventory inventory = bia.getInventory();
        // O MockBukkit também entrega itens nos lugares da armadura e da outra mão.
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, new ItemStack(Material.STONE, 64));
        }
        inventory.setItem(7, new ItemStack(Material.DIAMOND, 50));
        run(bia, "terreno aluguel buscar", "Ainda há 2 pilhas");
        assertEquals(64, inventory.getItem(7).getAmount());
        inventory.setItem(8, null);
        inventory.setItem(9, null);
        run(bia, "terreno aluguel buscar", "Você pegou tudo");
        assertEquals(new ItemStack(Material.DIAMOND, 26), inventory.getItem(8));
        assertEquals(new ItemStack(Material.STICK, 5), inventory.getItem(9));
        assertTrue(say(bia, "terreno aluguel buscar").contains("está vazio"));
        assertEquals(List.of(), query("SELECT * FROM rental_storage"));
    }

    @Test
    void administracaoTiraOTerrenoSemPerderNadaDoInquilino() throws Exception {
        Inventory chest = ((TestPlugin) plugin).containers.place(world.getBlockAt(4, 5, 4));
        rent("100 7d sempre 200");
        chest.addItem(new ItemStack(Material.DIAMOND, 4));
        PlayerMock admin = admin();
        admin.teleport(ana.getLocation());
        settle();
        say(admin, "terreno admin deletar 1");
        run(admin, "terreno admin deletar confirmar", "Vila");
        assertEquals(List.of("0"), query("SELECT COUNT(*) FROM claims WHERE abandoned_at IS NULL"));
        assertMoney(999.99, bia);
        run(bia, "terreno aluguel buscar", "Você pegou tudo");
        assertTrue(bia.getInventory().contains(new ItemStack(Material.DIAMOND, 4)));
    }

    @Test
    void dinheiroQueAEconomiaNaoAceitouEhEntregueDepois() throws Exception {
        economy.refusing = true;
        rent("100 7d");
        assertMoney(0, ana);
        economy.refusing = false;
        review();
        assertMoney(100, ana);
        review();
        assertMoney(100, ana);
    }
}
