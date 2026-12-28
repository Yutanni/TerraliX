package br.com.terralix.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class YamlFilesTest extends PluginTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void trocaArquivosAntigosQueNinguemMudou(int version) throws Exception {
        install("config.yml", old(version, "config.yml"));
        install("messages.yml", old(version, "messages.yml"));

        plugin.reload();

        assertEquals(resource("/config.yml"), read("config.yml"));
        assertEquals(resource("/messages.yml"), read("messages.yml"));
        assertEquals(List.of(old(version, "config.yml")), copies("config"));
        plugin.reload();
        assertEquals(1, copies("messages").size());
    }

    @Test
    void reinoDaVersaoAnteriorPerdeOsLimites() throws Exception {
        install("config.yml", old(3, "config.yml").replace("quantidade: 3", "quantidade: 7"));

        plugin.reload();

        assertEquals(7, plugin.settings().claims().maxClaims());
        assertTrue(plugin.settings().level(4).allowsArea(1_000_000_000));
        assertEquals(6000, plugin.settings().level(3).maxArea());
    }

    @Test
    void quemEscolheuOutroLimiteParaOReinoContinuaComEle() throws Exception {
        install("config.yml", old(3, "config.yml").replace("area: 10000", "area: 12000"));
        plugin.reload();
        assertEquals(12_000, plugin.settings().level(4).maxArea());
        assertEquals(Settings.Level.UNLIMITED, plugin.settings().level(4).maxMembers());
    }

    @Test
    void arquivosDaVersao102GanhamOAluguelNovo() throws Exception {
        install("config.yml", old(5, "config.yml").replace("por-jogador: 5", "por-jogador: 2"));
        install("messages.yml", old(4, "messages.yml").replace("Este contrato não é seu.", "Não é seu, não."));
        install("menus.yml", old(1, "menus.yml").replace("Seus aluguéis", "O que eu alugo"));

        plugin.reload();

        assertEquals(2, plugin.settings().rental().maxPerPlayer());
        assertEquals(72, plugin.settings().rental().withdrawal().toHours());
        String messages = read("messages.yml");
        assertTrue(messages.contains("Não é seu, não.") && messages.contains("guarda-volumes"));
        String menus = read("menus.yml");
        assertTrue(menus.contains("O que eu alugo") && menus.contains("condicoes-aluguel"));
    }

    @Test
    void mantemSoOQueFoiPersonalizado() throws Exception {
        install("config.yml", old(1, "config.yml").replace("area-inicial: 1000", "area-inicial: 1500").replace("quantidade: 3", "quantidade: 7")
                .replace("alcance: 32", "alcance: 20").replace("mundos-permitidos: []", "mundos-permitidos: [world]"));
        install("messages.yml", old(1, "messages.yml").replace("Este terreno não é seu.", "Opa, <red>não é seu!")
                .replace("Primeiro canto:", "Canto um:"));

        plugin.reload();

        Settings settings = plugin.settings();
        assertEquals(7, settings.claims().maxClaims());
        assertEquals(1500, settings.level(1).maxArea());
        assertEquals(3000, settings.level(2).maxArea());
        assertEquals(20, settings.highlight().range());
        assertEquals(60, settings.highlight().duration().toSeconds());
        assertTrue(settings.claims().allowsWorld("world"));
        assertFalse(settings.claims().allowsWorld("outro"));
        String config = read("config.yml");
        assertTrue(config.contains("# Quantos terrenos cada jogador pode ter."), config);
        assertFalse(config.contains("particulas"), config);

        PlayerMock player = server.addPlayer();
        createClaim(server.addPlayer(), 0, 0, 9, 9, "Casa");
        player.teleport(block(5, 5).getLocation());
        player.performCommand("terreno deletar");
        assertTrue(received(player).getLast().contains("Opa, não é seu!"));
        // Esta mensagem deixou de existir: não volta, mas continua na cópia.
        assertFalse(read("messages.yml").contains("Canto um"));
        assertTrue(copies("messages").getFirst().contains("Canto um"));
    }

    private void install(String name, String text) throws Exception {
        Files.writeString(plugin.getDataPath().resolve(name), text);
    }

    private String read(String name) throws Exception {
        return Files.readString(plugin.getDataPath().resolve(name));
    }

    private List<String> copies(String name) throws Exception {
        try (var files = Files.list(plugin.getDataPath())) {
            List<Path> found = files.filter(f -> f.getFileName().toString().startsWith(name + "-antigo-")).toList();
            return found.isEmpty() ? List.of() : List.of(Files.readString(found.getFirst()));
        }
    }

    private static String old(int version, String name) throws Exception {
        return resource("/versoes/" + version + "/" + name);
    }

    private static String resource(String path) throws Exception {
        try (InputStream in = YamlFilesTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
