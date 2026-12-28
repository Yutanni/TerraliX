package br.com.terralix.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class VaultTest extends PluginTest {

    private FakeEconomy economy;
    private PlayerMock owner;
    private PlayerMock member;

    @BeforeEach
    void createClaim() throws Exception {
        economy = ((TestPlugin) plugin).economy;
        owner = player("dona");
        createClaim(owner, 0, 0, 9, 9, "Casa");
        member = join(owner, "membro");
        economy.set(member.getUniqueId(), 1000);
    }

    private double money(PlayerMock player) {
        return economy.balance(player.getUniqueId());
    }

    @Test
    void membrosDepositamESoAdministradoresRetiram() throws Exception {
        run(member, "terreno cofre", "Ninguém guardou nada");
        run(member, "terreno cofre depositar 600", "Você guardou $600 no cofre de Casa");
        receivedUntil(owner, member.getName() + " guardou $600");
        assertEquals(400, money(member));
        assertTrue(say(member, "terreno cofre depositar 500").contains("você tem $400"));
        assertTrue(say(member, "terreno cofre depositar 0").contains("maior que zero"));
        assertTrue(say(member, "terreno cofre retirar 10").contains("Só quem é Administrador ou mais"));

        run(owner, "terreno cofre retirar 601", "O cofre não tem $601");
        run(owner, "terreno cofre retirar 250", "Você tirou $250");
        settle();
        assertEquals(250, money(owner));
        run(owner, "terreno cofre", "Cofre de Casa: $350");
        settle();
        assertEquals(List.of("350.0"), query("SELECT balance FROM claim_vaults"));
        assertEquals(List.of("600.0", "-250.0"), query("SELECT amount FROM claim_vault_entries ORDER BY id"));
        assertTrue(query("SELECT id FROM pending_payouts").isEmpty());

        PlayerMock stranger = player("estranha");
        stranger.teleport(owner.getLocation());
        assertFalse(say(stranger, "terreno cofre").contains("Cofre de"));
    }

    @Test
    void duasRetiradasAoMesmoTempoNaoTiramODobro() throws Exception {
        run(member, "terreno cofre depositar 600", "Você guardou $600");
        owner.performCommand("terreno cofre retirar 600");
        owner.performCommand("terreno cofre retirar 600");
        receivedUntil(owner, "O cofre não tem $600");
        settle();
        assertEquals(600, money(owner));
    }

    @Test
    void quemDeixaDeSerDonoLevaOCofre() throws Exception {
        run(member, "terreno cofre depositar 600", "Você guardou $600");
        say(owner, "terreno transferir " + member.getName());
        say(owner, "terreno transferir confirmar");
        run(member, "terreno transferencia aceitar", "agora é seu");
        settle();
        assertTrue(query("SELECT balance FROM claim_vaults").isEmpty());
        server.getScheduler().performTicks(1200);
        settle();
        assertEquals(600, money(owner));
        assertEquals(400, money(member));
    }

    @Test
    void excluirDevolveOCofreMesmoComAEconomiaForaDoAr() throws Exception {
        run(member, "terreno cofre depositar 600", "Você guardou $600");
        economy.available = false;
        say(owner, "terreno deletar");
        run(owner, "terreno deletar confirmar", "Casa");
        settle();
        assertEquals(List.of("600.0"), query("SELECT amount FROM pending_payouts"));
        assertEquals(0, money(owner));
        economy.available = true;
        server.getScheduler().performTicks(1200);
        settle();
        assertEquals(600, money(owner));
        assertTrue(query("SELECT id FROM pending_payouts").isEmpty());
    }
}
