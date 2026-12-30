package br.com.terralix.platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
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
        } catch (IOException | InvalidConfigurationException e) {
            // Sem o arquivo, ou enquanto o servidor grava nele, vale o que já foi lido.
        }
        return names.get(name.toLowerCase(Locale.ROOT));
    }

    /** Todo JSON é um YAML. O Gson do servidor muda de lugar conforme a versão, e o leitor de YAML está em todas. */
    private static Map<String, UUID> read(Path file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("jogadores: " + new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        Map<String, UUID> found = new HashMap<>();
        for (Map<?, ?> player : yaml.getMapList("jogadores")) {
            if (player.get("name") instanceof String name && player.get("uuid") instanceof String id) {
                try {
                    // Os mais recentes vêm primeiro: se dois tiveram o mesmo nome, vale o último a usar.
                    found.putIfAbsent(name.toLowerCase(Locale.ROOT), UUID.fromString(id));
                } catch (IllegalArgumentException e) {
                    throw new InvalidConfigurationException(e);
                }
            }
        }
        return found;
    }
}
