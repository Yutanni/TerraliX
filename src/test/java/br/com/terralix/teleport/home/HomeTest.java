package br.com.terralix.teleport.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.util.List;
import org.bukkit.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class HomeTest extends PluginTest {

    private PlayerMock ana;

    @BeforeEach
    void settings() throws Exception {
        configure("teleporte.espera-segundos", 0);
        configure("teleporte.intervalo-segundos.home", 0);
        ana = player("Ana");
        ana.teleport(new Location(world, 0.5, 5, 0.5));
    }

    @Test
    void criaMoveRenomeiaEExclui() throws Exception {
        assertTrue(say(ana, "home").contains("ainda não tem homes"));
        run(ana, "sethome", "Home casa criada");
        ana.teleport(new Location(world, 50.5, 5, 0.5));
        run(ana, "sethome CASA", "Home casa trazida");
        run(ana, "sethome mina", "Home mina criada");
        assertTrue(say(ana, "sethome mina velha").isEmpty() || query("SELECT COUNT(*) FROM homes").equals(List.of("2")));
        run(ana, "renamehome mina caverna", "agora se chama caverna");
        assertTrue(say(ana, "renamehome caverna casa").contains("já tem uma home chamada casa"));
        run(ana, "homes principal caverna", "home principal");
        run(ana, "homes descricao caverna Perto do rio", "atualizada");
        String list = say(ana, "homes");
        assertTrue(list.contains("(2 de 5)") && list.contains("★ caverna world (50, 5, 0) Perto do rio"), list);
        run(ana, "delhome caverna", "excluída");
        assertTrue(say(ana, "delhome caverna").contains("não tem uma home"));
        assertEquals(List.of("casa"), query("SELECT name FROM homes"));
    }

    @Test
    void limiteVemDoArquivoOuDaPermissao() throws Exception {
        configure("homes.limite", 1);
        run(ana, "sethome a", "criada");
        assertTrue(say(ana, "sethome b").contains("máximo de 1"));
        ana.addAttachment(plugin, "terralix.homes.limite.3", true);
        ana.addAttachment(plugin, "terralix.homes.limite.x", true);
        // Dois pedidos juntos também contam.
        ana.performCommand("sethome b");
        ana.performCommand("sethome c");
        ana.performCommand("sethome d");
        settle();
        assertEquals(List.of("3"), query("SELECT COUNT(*) FROM homes"));
    }

    @Test
    void amigoUsaAHomeCompartilhadaEFicaNoHistorico() throws Exception {
        PlayerMock bia = player("Bia");
        run(ana, "sethome casa", "criada");
        run(bia, "home Ana casa", "não compartilhou");
        run(ana, "homes compartilhar casa Bia", "agora pode ir");
        assertTrue(String.join("\n", received(bia)).contains("Ana compartilhou a home casa"));
        assertTrue(say(ana, "homes compartilhar casa Bia").contains("já pode ir"));
        bia.teleport(new Location(world, 80.5, 5, 0.5));
        run(bia, "homes amigos", "casa de Ana");
        run(bia, "home Ana casa", "Você chegou em casa");
        assertEquals(0, bia.getLocation().getBlockX());
        settle();
        run(ana, "homes historico", "Bia foi até casa");
        run(ana, "homes descompartilhar casa Bia", "não pode mais");
        run(bia, "home Ana casa", "não compartilhou");
    }

    @Test
    void homeEmTerrenoQueFechouNaoFuncionaMais() throws Exception {
        PlayerMock owner = player("Dono");
        createClaim(owner, 0, 0, 9, 9, "Casa");
        PlayerMock friend = join(owner, "membro");
        settle();
        run(friend, "sethome amigo", "criada");
        run(owner, "terreno membro remover " + friend.getName(), "não faz mais parte");
        received(friend);
        run(friend, "home amigo", "está fechado para você");
    }
}
