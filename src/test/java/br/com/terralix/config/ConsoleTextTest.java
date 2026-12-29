package br.com.terralix.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.PluginTest;
import br.com.terralix.TestPlugin;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConsoleTextTest extends PluginTest {

    @BeforeEach
    @Override
    protected void start() {
        TestPlugin.existingConfig = "idioma: en\n";
        super.start();
    }

    @AfterEach
    void forget() {
        TestPlugin.existingConfig = null;
        Language.use(Language.PORTUGUESE);
    }

    @Test
    void oConsoleFalaInglesEmCadaParteDoAviso() {
        ConsoleText console = plugin.console();
        assertEquals("TerraliX did not start. idioma must be pt or en; niveis.1.area must be a whole number from 1 to 9, or ilimitado",
                console.translate("TerraliX não foi iniciado. idioma deve ser pt ou en; "
                        + "niveis.1.area deve ser um número inteiro de 1 a 9 ou ilimitado"));
        assertEquals("The economy plugin refused $5 for Ana (Conta $1 inexistente). TerraliX will keep trying.",
                console.translate("A economia recusou $5 para Ana (Conta $1 inexistente). O plugin vai continuar tentando."));
        assertEquals("Um aviso novo", console.translate("Um aviso novo"));
    }

    @Test
    void osDetalhesDeUmRegistroSaoTraduzidos() {
        assertEquals("subclaim 3; price=5.0; period=7d; charges=1; deposit=0.0",
                plugin.console().translate("subterreno 3; preço=5.0; prazo=7d; cobranças=1; caução=0.0"));
    }

    /** As falhas aparecem nos piores momentos, então nenhuma pode ficar sem tradução. */
    @Test
    void todaFalhaEscritaNoCodigoTemTraducao() throws IOException {
        Pattern failure = Pattern.compile("\"(Falha ao [^\"]*)\"(\\s*\\+)?");
        List<String> missing = new ArrayList<>();
        try (Stream<Path> sources = Files.walk(Path.of("src/main/java"))) {
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                failure.matcher(Files.readString(source)).results()
                        .map(found -> found.group(1) + (found.group(2) == null ? "" : "1."))
                        .filter(text -> plugin.console().translate(text).equals(text)).forEach(missing::add);
            }
        }
        assertEquals(List.of(), missing);
    }

    @Test
    void oErroDoReloadTambemApareceEmIngles() throws Exception {
        replace("config.yml", "idioma: en", "idioma: fr");
        String reply = say(admin(), "claim admin reload");
        assertTrue(reply.contains("idioma must be pt or en"), reply);
    }

    @Test
    void oRegistroDoPluginSaiTraduzido() {
        List<String> written = new ArrayList<>();
        plugin.getLogger().addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                written.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        plugin.getLogger().info("Backup automático criado: x.db");
        assertEquals(List.of("Automatic backup created: x.db"), written);
    }
}
