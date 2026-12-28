package br.com.terralix.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.claims.Perk;
import br.com.terralix.economy.ShopItem;
import br.com.terralix.permissions.ClaimAction;
import br.com.terralix.permissions.ClaimRole;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.MockBukkit;

class SettingsTest {

    private static final Set<String> MODULES =
            Set.of("backup", "terrenos", "protecao", "membros", "teleporte", "homes", "warps", "economia",
                    "aluguel", "registros", "visitas", "reputacao", "conquistas", "correio", "portais", "placas", "anuncios",
                    "inatividade", "imobiliaria", "menus", "saldo", "voo", "mapa", "tutorial", "chat", "cofre");

    /** O servidor simulado conhece os itens do jogo. */
    @BeforeEach
    void start() {
        MockBukkit.mock();
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    @Test
    void configOriginalEValido() throws Exception {
        Settings settings = Settings.from(original());

        assertEquals(MODULES, settings.enabledModules());
        assertEquals(List.of("Acampamento", "Vila", "Cidade", "Reino"),
                settings.levels().stream().map(Settings.Level::name).toList());
        assertEquals(new Settings.Level("Acampamento", 1000, 10, 2, 0, Duration.ZERO, 0, Set.of(Perk.WELCOME)), settings.level(1));
        Settings.Level kingdom = settings.level(4);
        assertTrue(kingdom.allowsArea(Long.MAX_VALUE));
        assertEquals("∞", Settings.Level.text(kingdom.maxMembers()));
        assertEquals(20, kingdom.maxSubdivisions());
        assertEquals(Set.of(Perk.values()), kingdom.perks());
        assertFalse(settings.level(3).allowsArea(6_001));
        assertEquals(Set.of(), settings.roleDefaults().get(ClaimRole.VISITOR));
        assertEquals(Set.of(ClaimAction.values()), settings.roleDefaults().get(ClaimRole.BUILDER));
        assertEquals(3, settings.claims().maxClaims());
        assertTrue(settings.claims().allowsWorld("qualquer"));
        assertTrue(settings.protection().lockLoginOnFailure());
        assertEquals("terralix.db", settings.databaseFile());
        assertEquals(new Settings.Backup(Duration.ofHours(6), 20), settings.backup());
    }

    @Test
    void chavesAusentesUsamOValorOriginal() throws Exception {
        YamlConfiguration server = new YamlConfiguration();
        server.loadFromString("backup:\n  manter: 3\nmodulos:\n  antigo: true\n");
        server.setDefaults(original());

        Settings settings = Settings.from(server);

        assertEquals(new Settings.Backup(Duration.ofHours(6), 3), settings.backup());
        assertTrue(settings.enabledModules().containsAll(MODULES));
        assertTrue(settings.enabledModules().contains("antigo"));
        assertEquals("<gray>Novato", settings.social().title(5));
        assertEquals(2500, settings.economy().shop().get(ShopItem.AREA).price());
    }

    @Test
    void niveisDoServidorNaoSeMisturamComOsOriginais() throws Exception {
        YamlConfiguration server = new YamlConfiguration();
        server.loadFromString("""
                niveis:
                  1: {nome: Sítio, area: 500, membros: 4, subterrenos: 1, experiencia: 0, dias: 0}
                  2: {nome: Fazenda, area: 400, membros: 8, subterrenos: 1, experiencia: 10, dias: 1}
                """);
        server.setDefaults(original());

        Settings settings = Settings.from(server);

        assertEquals(2, settings.levels().size());
        // Subir de nível nunca diminui o limite, e níveis que deixaram de existir usam o maior.
        assertEquals(500, settings.level(2).maxArea());
        assertEquals("Fazenda", settings.level(4).name());
    }

    @Test
    void informaTodosOsProblemasDeUmaVez() {
        YamlConfiguration yaml = original();
        yaml.set("backup.manter", 0);
        yaml.set("backup.intervalo-horas", "seis");
        yaml.set("modulos.backup", "talvez");
        yaml.set("terrenos.ferramenta", "ENXADA_MAGICA");
        yaml.set("protecao.fogo", "sim");
        yaml.set("niveis.3.area", 0);
        yaml.set("niveis.3.membros", "muitos");
        yaml.set("cargos.membro", List.of("portas", "voar"));
        yaml.set("versao-config", Settings.CONFIG_VERSION + 1);

        String message = assertThrows(ConfigException.class, () -> Settings.from(yaml)).getMessage();

        assertTrue(message.contains("backup.manter"), message);
        assertTrue(message.contains("backup.intervalo-horas"), message);
        assertTrue(message.contains("modulos.backup"), message);
        assertTrue(message.contains("terrenos.ferramenta"), message);
        assertTrue(message.contains("protecao.fogo"), message);
        assertTrue(message.contains("niveis.3.area"), message);
        assertTrue(message.contains("niveis.3.membros"), message);
        assertTrue(message.contains("voar"), message);
        assertTrue(message.contains("mais nova"), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "../fora.db", "pasta/dados.db", "C:\\dados.db", "dados.txt", ".db"})
    void recusaArquivoDeBancoForaDaPasta(String file) {
        YamlConfiguration yaml = original();
        yaml.set("banco-de-dados.arquivo", file);

        assertThrows(ConfigException.class, () -> Settings.from(yaml));
    }

    private static YamlConfiguration original() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                SettingsTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
    }
}
