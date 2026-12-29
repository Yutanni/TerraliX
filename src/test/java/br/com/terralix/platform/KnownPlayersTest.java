package br.com.terralix.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KnownPlayersTest {

    private static final UUID ANA = new UUID(1, 1);
    private static final UUID BIA = new UUID(2, 2);

    @TempDir
    private Path folder;

    private void write(Path file, String text, int second) throws Exception {
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(Instant.ofEpochSecond(second)));
    }

    private static String entry(String name, UUID id) {
        return "{\"name\":\"" + name + "\",\"uuid\":\"" + id + "\",\"expiresOn\":\"2027-01-01 00:00:00 +0000\"}";
    }

    @Test
    void leDeNovoSoQuandoOArquivoMuda() throws Exception {
        Path file = folder.resolve("usercache.json");
        KnownPlayers known = new KnownPlayers(file);
        assertNull(known.find("Ana"));
        write(file, "[" + entry("Ana", ANA) + "]", 1);
        assertEquals(ANA, known.find("ana"));
        assertNull(known.find("Bia"));
        // Quem usa o nome hoje aparece antes de quem já usou.
        write(file, "[" + entry("Bia", BIA) + "," + entry("Bia", ANA) + "]", 2);
        assertEquals(BIA, known.find("BIA"));
        assertNull(known.find("Ana"));
        // Pego no meio de uma gravação, continua valendo o que já foi lido.
        write(file, "[" + entry("Ana", ANA).substring(0, 20), 3);
        assertEquals(BIA, known.find("Bia"));
        write(file, "[" + entry("Ana", ANA) + "]", 4);
        assertEquals(ANA, known.find("Ana"));
    }
}
