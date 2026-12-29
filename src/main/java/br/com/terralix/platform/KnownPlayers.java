package br.com.terralix.platform;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Os nomes que o próprio servidor guarda no {@code usercache.json}. No Spigot, a API só acha alguém pelo
 * nome consultando a internet, o que trava o servidor.
 */
final class KnownPlayers {

    private final Path file;
    private Map<String, UUID> names = Map.of();
    private @Nullable FileTime readAt;

    KnownPlayers(Path file) {
        this.file = file;
    }

    @Nullable UUID find(String name) {
        try {
            FileTime changed = Files.getLastModifiedTime(file);
            if (!changed.equals(readAt)) {
                names = read(file);
                readAt = changed;
            }
        } catch (IOException | JsonParseException | IllegalStateException e) {
            // Sem o arquivo, ou enquanto o servidor grava nele, vale o que já foi lido.
        }
        return names.get(name.toLowerCase(Locale.ROOT));
    }

    private static Map<String, UUID> read(Path file) throws IOException {
        Map<String, UUID> found = new HashMap<>();
        try (Reader reader = Files.newBufferedReader(file)) {
            for (JsonElement entry : JsonParser.parseReader(reader).getAsJsonArray()) {
                JsonObject player = entry.getAsJsonObject();
                if (player.has("name") && player.has("uuid")) {
                    // Os mais recentes vêm primeiro: se dois tiveram o mesmo nome, vale o último a usar.
                    found.putIfAbsent(player.get("name").getAsString().toLowerCase(Locale.ROOT),
                            UUID.fromString(player.get("uuid").getAsString()));
                }
            }
        } catch (IllegalArgumentException e) {
            throw new JsonParseException(e);
        }
        return found;
    }
}
