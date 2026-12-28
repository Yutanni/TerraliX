package br.com.terralix.teleport.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import br.com.terralix.economy.FakeEconomy;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class WarpTest extends PluginTest {

    @Test
    void administradorCriaEJogadorUsa() throws Exception {
        configure("teleporte.espera-segundos", 0);
        PlayerMock admin = admin();
        admin.teleport(new Location(world, 200.5, 5, 0.5));
        run(admin, "warpadmin criar loja", "criado");
        assertTrue(say(admin, "warpadmin criar LOJA").contains("Já existe"));
        run(admin, "warpadmin descricao loja Compre e venda", "atualizado");
        run(admin, "warpadmin espera loja 60", "1 min");
        run(admin, "warpadmin permissao loja terralix.warp.vip", "exige a permissão");
        admin.getInventory().setItemInMainHand(new ItemStack(Material.EMERALD));
        run(admin, "warpadmin icone loja", "atualizado");
        plugin.reload();

        PlayerMock player = player("Ana");
        assertTrue(say(player, "warp").contains("Não há warps"));
        assertTrue(say(player, "warp loja").contains("não pode usar"));
        assertTrue(say(player, "warpadmin excluir loja").isEmpty() || query("SELECT COUNT(*) FROM warps").equals(List.of("1")));
        run(admin, "warpadmin permissao loja", "Todos podem usar");
        assertTrue(say(player, "warp").contains("loja Compre e venda"));
        run(player, "warp loja", "Você chegou em loja");
        assertEquals(200, player.getLocation().getBlockX());
        assertTrue(say(player, "warp loja").contains("Espere"));
        assertEquals(List.of("EMERALD"), query("SELECT icon FROM warps"));
        run(admin, "warpadmin excluir loja", "excluído");
        assertTrue(say(player, "warp loja").contains("Não há um warp"));
    }

    @Test
    void warpPagoPrecisaDeEconomia() throws Exception {
        configure("teleporte.espera-segundos", 0);
        PlayerMock admin = admin();
        run(admin, "warpadmin criar vip", "criado");
        run(admin, "warpadmin custo vip 50", "custa $50");
        FakeEconomy economy = ((TestPlugin) plugin).economy;
        PlayerMock ana = player("Ana");
        assertTrue(say(ana, "warp vip").contains("e você não tem esse valor"));
        economy.set(ana.getUniqueId(), 80);
        run(ana, "warp vip", "Você chegou em vip");
        assertEquals(30, economy.balance(ana.getUniqueId()));
        economy.available = false;
        assertTrue(say(player("Bia"), "warp vip").contains("sem economia"));
    }
}
