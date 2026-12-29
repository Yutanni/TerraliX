package br.com.terralix.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** O plugin inteiro com {@code idioma: en}. */
class EnglishTest extends PluginTest {

    private static final Pattern CLICK = Pattern.compile("<click:([a-z_]+:'[^']*')>");
    private static final Pattern TAG = Pattern.compile("<([a-z][a-z0-9-]*)>");
    private static final Pattern PORTUGUESE = Pattern.compile("/(terreno|correio|proteger)\\b");

    @BeforeEach
    @Override
    protected void start() {
        TestPlugin.existingConfig = resource("/config.yml").replace("idioma: pt", "idioma: en")
                .replace("quantidade: 3", "quantidade: 7").replace("nome: Vila", "nome: Aldeia");
        super.start();
    }

    @AfterEach
    void forget() {
        TestPlugin.existingConfig = null;
        Language.use(Language.PORTUGUESE);
    }

    @Test
    void osArquivosPassamParaIngles() throws Exception {
        String config = Files.readString(plugin.getDataPath().resolve("config.yml"));
        assertTrue(config.startsWith("# TerraliX - main configuration"), config);
        assertEquals(7, plugin.settings().claims().maxClaims());
        assertEquals("Aldeia", plugin.settings().level(2).name());
        assertEquals("City", plugin.settings().level(3).name());
        assertEquals(resource("/en/messages.yml"), Files.readString(plugin.getDataPath().resolve("en/messages.yml")));
        assertTrue(Files.exists(plugin.getDataPath().resolve("en/menus.yml")));
        assertFalse(Files.exists(plugin.getDataPath().resolve("messages.yml")));

        plugin.reload();
        assertEquals(config, Files.readString(plugin.getDataPath().resolve("config.yml")));
    }

    /** O original antigo também precisa existir em inglês, ou o plugin não liga depois de atualizado. */
    @ParameterizedTest
    @ValueSource(ints = {10, 11})
    void asMensagensDeUmaVersaoAntigaSaoAtualizadas(int version) throws Exception {
        String old = resource("/versoes/" + version + "/en/messages.yml");
        Files.writeString(plugin.getDataPath().resolve("en/messages.yml"), old.replace("Your storage is empty.", "Nothing here."));
        plugin.reload();
        String updated = Files.readString(plugin.getDataPath().resolve("en/messages.yml"));
        assertTrue(updated.contains("Nothing here.") && updated.contains("versao-mensagens: 12"), updated);
    }

    @Test
    void trocarDeIdiomaEsperaOReinicio() throws Exception {
        PlayerMock admin = admin();
        replace("config.yml", "idioma: en", "idioma: pt");
        String reply = say(admin, "claim admin reload");
        assertTrue(reply.contains("The language only changes when the server restarts."), reply);
        assertTrue(say(admin, "claim help").contains("/claim"));
        assertTrue(Files.readString(plugin.getDataPath().resolve("config.yml")).startsWith("# TerraliX - configuração"));
    }

    @Test
    void oQueNinguemNomeouGanhaNomeEmIngles() throws Exception {
        PlayerMock owner = player("Olivia");
        select(owner, 0, 0, 29, 29);
        receivedUntil(owner, "claimed Claim 1");
        owner.teleport(block(5, 5).getLocation());
        owner.performCommand("sethome");
        settle();
        assertEquals(List.of("home"), query("SELECT name FROM homes"));
    }

    @Test
    void osComandosFuncionamEmIngles() throws Exception {
        PlayerMock owner = player("Olivia");
        owner.performCommand("claim create Home");
        select(owner, 0, 0, 29, 29);
        receivedUntil(owner, "claimed Home");
        owner.teleport(block(5, 5).getLocation());
        assertEquals(List.of("Home"), query("SELECT name FROM claims"));

        PlayerMock guest = player("Gus");
        owner.performCommand("claim member add Gus builder");
        settle();
        guest.performCommand("claim invite accept 1");
        settle();
        assertEquals(List.of("BUILDER"), query("SELECT role FROM claim_members"));

        owner.performCommand("claim permission role member break allow");
        settle();
        assertEquals(List.of("1"), query("SELECT COUNT(*) FROM claim_permissions"));
        owner.performCommand("claim rules explosions yes");
        settle();
        assertEquals(List.of("EXPLOSIONS"), query("SELECT flag FROM claim_flags"));
        // O nome em português continua valendo, com as respostas no idioma do servidor.
        owner.performCommand("terreno nome Cottage");
        settle();
        assertEquals(List.of("Cottage"), query("SELECT name FROM claims"));

        String shown = String.join("\n", received(owner)) + say(owner, "claim permission") + say(owner, "claim rules")
                + say(owner, "claim info") + say(owner, "claim color nothing");
        assertFalse(PORTUGUESE.matcher(shown).find(), shown);
        assertTrue(shown.contains("light-blue"), shown);
    }

    @Test
    void aAjudaSoMostraComandosQueExistem() {
        PlayerMock admin = admin();
        TreeSet<String> usages = new TreeSet<>();
        for (int page = 1; page <= 30; page++) {
            say(admin, "claim help " + page).lines().filter(line -> line.contains("/")).forEach(usages::add);
        }
        assertTrue(usages.size() > 130, usages.toString());
        for (String usage : usages) {
            assertFalse(PORTUGUESE.matcher(usage).find(), usage);
            // Os acentos só existem nas explicações que ninguém traduziu.
            assertTrue(usage.chars().allMatch(c -> c < 0xC0 || c > 0xFF), usage);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"messages.yml", "menus.yml", "config.yml"})
    void osArquivosTemOMesmoConteudo(String name) throws Exception {
        YamlConfiguration original = yaml("/" + name);
        YamlConfiguration english = yaml("/en/" + name);
        assertEquals(original.getKeys(true), english.getKeys(true));
        for (String key : original.getKeys(true)) {
            if (original.isConfigurationSection(key)) {
                continue;
            }
            String text = String.valueOf(original.get(key));
            String translated = String.valueOf(english.get(key));
            assertEquals(found(CLICK, text), found(CLICK, translated), key);
            assertEquals(new TreeSet<>(found(TAG, text)), new TreeSet<>(found(TAG, translated)), key);
        }
    }

    private static List<String> found(Pattern pattern, String text) {
        return pattern.matcher(text).results().map((MatchResult match) -> match.group(1)).sorted().toList();
    }

    private static YamlConfiguration yaml(String path) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(resource(path));
        return yaml;
    }

    private static String resource(String path) {
        try (InputStream in = EnglishTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
