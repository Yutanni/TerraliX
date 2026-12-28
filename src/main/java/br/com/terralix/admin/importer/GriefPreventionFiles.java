package br.com.terralix.admin.importer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * Lê a pasta {@code plugins/GriefPreventionData}. O formato é o mesmo desde a versão 15: um arquivo yml por terreno e um
 * de texto por jogador. Nada nela é mudado.
 */
final class GriefPreventionFiles {

    /**
     * @param blocks     blocos de cada jogador: os que ganhou jogando mais os que recebeu
     * @param unreadable arquivos que não deu para entender
     */
    record Content(List<ForeignClaim> claims, Map<UUID, Long> blocks, List<String> unreadable) {
    }

    private static final String EVERYONE = "public";

    private final Path folder;

    GriefPreventionFiles(Path folder) {
        this.folder = folder;
    }

    boolean exist() {
        return Files.isDirectory(folder.resolve("ClaimData"));
    }

    Content read() throws IOException {
        List<ForeignClaim> claims = new ArrayList<>();
        Map<UUID, Long> blocks = new HashMap<>();
        List<String> unreadable = new ArrayList<>();
        for (Path file : files("ClaimData")) {
            String name = file.getFileName().toString();
            // Os que começam com _ guardam números do próprio plugin.
            if (name.startsWith("_") || !name.endsWith(".yml")) {
                continue;
            }
            try {
                claims.add(claim(Long.parseLong(name.substring(0, name.length() - ".yml".length())), Files.readString(file)));
            } catch (IOException | InvalidConfigurationException | IllegalArgumentException e) {
                unreadable.add(name);
            }
        }
        for (Path file : files("PlayerData")) {
            Optional<UUID> player = uuid(file.getFileName().toString());
            // Os outros são os blocos que um grupo inteiro recebia.
            if (player.isEmpty()) {
                continue;
            }
            try {
                List<String> lines = Files.readAllLines(file);
                blocks.put(player.get(), Long.parseLong(lines.get(1).strip()) + Long.parseLong(lines.get(2).strip()));
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
                unreadable.add(file.getFileName().toString());
            }
        }
        return new Content(claims, blocks, unreadable);
    }

    private List<Path> files(String name) throws IOException {
        Path inside = folder.resolve(name);
        if (!Files.isDirectory(inside)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(inside)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static ForeignClaim claim(long id, String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        String[] lesser = corner(yaml, "Lesser Boundary Corner");
        String[] greater = corner(yaml, "Greater Boundary Corner");
        int x1 = Integer.parseInt(lesser[1]);
        int z1 = Integer.parseInt(lesser[3]);
        int x2 = Integer.parseInt(greater[1]);
        int z2 = Integer.parseInt(greater[3]);

        Map<UUID, Trust> people = new HashMap<>();
        Trust everyone = null;
        int groups = 0;
        for (Trust trust : Trust.values()) {
            for (String who : yaml.getStringList(switch (trust) {
                case ACCESS -> "Accessors";
                case CONTAINERS -> "Containers";
                case BUILD -> "Builders";
            })) {
                Optional<UUID> player = uuid(who);
                if (player.isPresent()) {
                    // A maior vem por último e vale.
                    people.put(player.get(), trust);
                } else if (who.equalsIgnoreCase(EVERYONE)) {
                    everyone = trust;
                } else {
                    groups++;
                }
            }
        }
        Set<UUID> managers = new HashSet<>();
        yaml.getStringList("Managers").forEach(who -> uuid(who).ifPresent(managers::add));
        long parent = yaml.getLong("Parent Claim ID", -1);
        return new ForeignClaim(id, parent < 0 ? null : parent, lesser[0], Math.min(x1, x2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(z1, z2), uuid(yaml.getString("Owner", "")).orElse(null), people, managers, everyone,
                yaml.getBoolean("inheritNothing"), groups);
    }

    /** O mundo, x, y e z. */
    private static String[] corner(YamlConfiguration yaml, String key) {
        String[] parts = yaml.getString(key, "").split(";");
        if (parts.length < 4) {
            throw new IllegalArgumentException(key);
        }
        return parts;
    }

    private static Optional<UUID> uuid(@Nullable String text) {
        try {
            return text == null || text.length() != 36 ? Optional.empty() : Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
