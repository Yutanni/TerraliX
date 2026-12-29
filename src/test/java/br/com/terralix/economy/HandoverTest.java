package br.com.terralix.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Itens e dinheiro que o plugin guarda saem do banco uma vez só, mesmo quando o servidor cai no meio. */
class HandoverTest extends PluginTest {

    private FakeEconomy economy;
    private PlayerMock ana;

    @BeforeEach
    void prepare() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        ana = player("Ana");
    }

    private void store(ItemStack item) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : item.serializeAsBytes()) {
            hex.append(String.format("%02x", b));
        }
        execute("INSERT INTO rental_storage (player_uuid, place, item, created_at) VALUES ('" + ana.getUniqueId()
                + "', 'Vila/Loja', x'" + hex + "', 1)");
    }

    private void owe(double amount) throws Exception {
        execute("INSERT INTO pending_payouts (player_uuid, amount, reason, created_at) VALUES ('" + ana.getUniqueId()
                + "', " + amount + ", 'aluguel de Vila/Loja', 1)");
    }

    private double money() {
        return economy.balance(ana.getUniqueId());
    }

    private int diamonds() {
        int total = 0;
        for (ItemStack item : ana.getInventory().getContents()) {
            total += item != null && item.getType() == Material.DIAMOND ? item.getAmount() : 0;
        }
        return total;
    }

    /** O tempo entre duas tentativas de pagamento. */
    private void minute() throws InterruptedException {
        server.getScheduler().performTicks(1200);
        settle();
    }

    /** @param before o que muda com o servidor parado, para imitar uma queda */
    private void restart(String before) throws Exception {
        double balance = money();
        boolean available = economy.available;
        plugin.onDisable();
        execute(before);
        TestPlugin.existingDatabase = Files.readAllBytes(plugin.getDataPath().resolve("terralix.db"));
        MockBukkit.unmock();
        try {
            start();
        } finally {
            TestPlugin.existingDatabase = null;
        }
        economy = ((TestPlugin) plugin).economy;
        economy.available = available;
        UUID id = ana.getUniqueId();
        ana = new PlayerMock(server, "Ana", id);
        server.addPlayer(ana);
        economy.set(id, balance);
        settle();
        received(ana);
    }

    @Test
    void doisPedidosAoMesmoTempoEntregamUmaVezSo() throws Exception {
        store(new ItemStack(Material.DIAMOND, 10));
        plugin.reload();
        ana.performCommand("terreno aluguel buscar");
        ana.performCommand("terreno aluguel buscar");
        settle();
        assertEquals(10, diamonds());
        assertTrue(query("SELECT id FROM rental_storage").isEmpty());
        assertEquals(List.of("diamond x10"), query("SELECT details FROM claim_logs WHERE action = 'STORAGE_COLLECTED'"));
    }

    @Test
    void itensDeUmaEntregaInterrompidaEsperamAAdministracao() throws Exception {
        store(new ItemStack(Material.DIAMOND, 10));
        store(new ItemStack(Material.STICK, 5));
        restart("UPDATE rental_storage SET state = 'DELIVERING' WHERE id = 1");
        assertEquals(List.of("REVIEW", "WAITING"), query("SELECT state FROM rental_storage ORDER BY id"));

        String shown = say(ana, "terreno aluguel buscar");
        assertTrue(shown.contains("1 pilhas de itens esperam a conferência"), shown);
        receivedUntil(ana, "Você pegou tudo");
        assertEquals(0, diamonds());
        assertTrue(ana.getInventory().contains(Material.STICK));
        assertFalse(say(ana, "terreno aluguel buscar").contains("está vazio"));

        PlayerMock admin = admin();
        settle();
        run(admin, "terreno admin entregas Ana", "1 pilha(s) de itens e $0");
        run(admin, "terreno admin entregas confirmar", "1 pilha(s) de Ana voltaram");
        assertTrue(say(admin, "terreno admin entregas confirmar").contains("nada"));
        run(ana, "terreno aluguel buscar", "Você pegou tudo");
        assertEquals(10, diamonds());
        run(admin, "terreno admin entregas Ana", "não tem nenhuma entrega");
        assertEquals(List.of("jogador=" + ana.getUniqueId() + "; pilhas=1; dinheiro=0.0"),
                query("SELECT details FROM claim_logs WHERE action = 'DELIVERY_RELEASED'"));
    }

    @Test
    void soAAdministracaoVeAsEntregas() {
        say(ana, "terreno admin entregas Ana");
        assertTrue(query("SELECT id FROM claim_logs WHERE action = 'DELIVERY_RELEASED'").isEmpty());
        assertFalse(say(ana, "terreno admin entregas confirmar").contains("voltaram"));
    }

    @Test
    void dinheiroDeUmaEntregaInterrompidaNaoEPagoDeNovoSozinho() throws Exception {
        economy.available = false;
        owe(300);
        owe(50);
        restart("UPDATE pending_payouts SET state = 'DELIVERING' WHERE id = 1");
        economy.available = true;
        minute();
        minute();
        assertEquals(50, money());
        assertEquals(List.of("300.0"), query("SELECT amount FROM pending_payouts WHERE state = 'REVIEW'"));

        PlayerMock admin = admin();
        settle();
        run(admin, "terreno admin entregas Ana", "0 pilha(s) de itens e $300");
        run(admin, "terreno admin entregas confirmar", "$300 volta");
        settle();
        assertEquals(350, money());
        assertTrue(query("SELECT id FROM pending_payouts").isEmpty());
    }

    @Test
    void umErroDaEconomiaNoMeioDoPagamentoNaoPagaDuasVezes() throws Exception {
        owe(300);
        economy.crashing = true;
        minute();
        economy.crashing = false;
        minute();
        minute();
        assertEquals(300, money());
        assertEquals(List.of("REVIEW"), query("SELECT state FROM pending_payouts"));
    }

    @Test
    void umPagamentoRecusadoContinuaEsperando() throws Exception {
        owe(300);
        economy.refusing = true;
        minute();
        assertEquals(List.of("WAITING"), query("SELECT state FROM pending_payouts"));
        restart("SELECT 1");
        economy.refusing = false;
        minute();
        assertEquals(300, money());
        minute();
        assertEquals(300, money());
        assertTrue(query("SELECT id FROM pending_payouts").isEmpty());
    }

    @Test
    void umaPilhaIlegivelNaoImpedeAsOutras() throws Exception {
        execute("INSERT INTO rental_storage (player_uuid, place, item, created_at) VALUES ('" + ana.getUniqueId()
                + "', 'Vila/Loja', x'00', 1)");
        store(new ItemStack(Material.DIAMOND, 10));
        plugin.reload();
        ana.performCommand("terreno aluguel buscar");
        settle();
        assertEquals(10, diamonds());
        assertEquals(List.of("REVIEW"), query("SELECT state FROM rental_storage"));
    }

    @Test
    void desligarNoMeioDeUmPedidoNaoPrendeOsItens() throws Exception {
        store(new ItemStack(Material.DIAMOND, 10));
        plugin.reload();
        ana.performCommand("terreno aluguel buscar");
        // A reserva já foi pedida ao banco, mas nada chegou à mão do jogador.
        restart("SELECT 1");
        assertEquals(0, diamonds());
        assertEquals(List.of("WAITING"), query("SELECT state FROM rental_storage"));
        run(ana, "terreno aluguel buscar", "Você pegou tudo");
        assertEquals(10, diamonds());
    }

    @Test
    void umErroAntesDeComecarTambemViraFalha() {
        CompletableFuture<Object> work = Payments.attempt(() -> {
            throw new IllegalStateException("não começou");
        });
        assertTrue(work.isCompletedExceptionally());
    }
}
