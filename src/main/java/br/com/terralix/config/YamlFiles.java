package br.com.terralix.config;

import br.com.terralix.utils.Api;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.file.YamlConfigurationOptions;
import org.bukkit.plugin.Plugin;

/**
 * Lê os arquivos YAML da pasta do plugin.
 *
 * <p>Não usa {@code JavaPlugin#reloadConfig()} porque ele troca um arquivo com erro de
 * sintaxe por uma configuração vazia; aqui o erro chega a quem pediu a leitura.
 */
public final class YamlFiles {

    /** Chaves que mudaram de nome, do nome antigo para o atual. */
    private static final Map<String, String> RENAMED = Map.of(
            "particulas.duracao-segundos", "destaque.duracao-segundos",
            "particulas.alcance", "destaque.alcance",
            "terrenos.limites.area-inicial", "niveis.1.area",
            "terrenos.limites.saldo-de-blocos", "saldo.inicial");

    private static final String CONFIG = "config.yml";
    private static final String CONFIG_VERSION_KEY = "versao-config";

    private static final DateTimeFormatter COPY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");

    private YamlFiles() {
    }

    /**
     * Lê o config.yml. As chaves são as mesmas em todos os idiomas, mas os comentários e alguns
     * nomes mudam: quando o administrador escolhe outro idioma, o arquivo passa para ele.
     */
    public static YamlConfiguration loadConfig(Plugin plugin) throws ConfigException {
        Path file = plugin.getDataFolder().toPath().resolve(CONFIG);
        YamlConfiguration yaml = load(plugin, CONFIG, CONFIG_VERSION_KEY);
        // Um idioma que não existe vira um erro em Settings, com os outros problemas do arquivo.
        Language chosen = Language.byId(yaml.getString("idioma")).orElse(null);
        if (chosen == null) {
            return yaml;
        }
        try {
            Optional<Language> written = writtenIn(plugin, Files.readString(file));
            if (written.isPresent() && written.get() != chosen) {
                rewrite(plugin, file, yaml, CONFIG_VERSION_KEY, written.get().file(CONFIG), chosen.file(CONFIG));
                yaml = parse(CONFIG, Files.readString(file));
            }
        } catch (IOException e) {
            throw new ConfigException("Não foi possível ler ou atualizar " + CONFIG + ": " + e.getMessage(), e);
        }
        yaml.setDefaults(parse(CONFIG, bundled(plugin, chosen.file(CONFIG))));
        return yaml;
    }

    /** O idioma escolhido no config.yml, sem conferir nem mudar o arquivo. */
    public static Language chosenLanguage(Plugin plugin) {
        // Um arquivo com erro vira uma configuração vazia aqui. Quem explica o erro é loadConfig.
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            Path file = plugin.getDataFolder().toPath().resolve(CONFIG);
            yaml.loadFromString(Files.exists(file) ? Files.readString(file) : "");
        } catch (IOException | InvalidConfigurationException e) {
            return Language.PORTUGUESE;
        }
        return Language.byId(yaml.getString("idioma")).orElse(Language.PORTUGUESE);
    }

    /** O idioma dos comentários, pela primeira linha. Um arquivo sem ela fica como está. */
    private static Optional<Language> writtenIn(Plugin plugin, String text) throws ConfigException {
        for (Language language : Language.values()) {
            if (firstLine(bundled(plugin, language.file(CONFIG))).equals(firstLine(text))) {
                return Optional.of(language);
            }
        }
        return Optional.empty();
    }

    private static String firstLine(String text) {
        return text.lines().findFirst().orElse("").strip();
    }

    /**
     * Cria o arquivo na primeira vez e o atualiza se for de uma versão antiga do plugin. Chaves
     * ausentes usam o valor que vem no jar.
     *
     * @param versionKey chave que guarda o número do formato; sem ela, o arquivo é do formato 1
     */
    public static YamlConfiguration load(Plugin plugin, String name, String versionKey) throws ConfigException {
        Path file = plugin.getDataFolder().toPath().resolve(name);
        YamlConfiguration original = parse(name, bundled(plugin, name));
        try {
            if (!Files.exists(file)) {
                plugin.saveResource(name, false);
            }
            YamlConfiguration yaml = parse(name, Files.readString(file));
            int version = yaml.getInt(versionKey, 1);
            if (version >= 1 && version < original.getInt(versionKey)) {
                rewrite(plugin, file, yaml, versionKey, "versoes/" + version + "/" + name, name);
                yaml = parse(name, Files.readString(file));
            }
            yaml.setDefaults(original);
            return yaml;
        } catch (IOException e) {
            throw new ConfigException("Não foi possível ler ou atualizar " + name + ": " + e.getMessage(), e);
        }
    }

    /**
     * Troca o arquivo por outro do jar, mantendo só o que o administrador tinha mudado. O arquivo
     * anterior fica guardado ao lado.
     *
     * @param from o arquivo do jar que deu origem ao que está na pasta
     * @param to   o arquivo do jar que entra no lugar
     */
    private static void rewrite(Plugin plugin, Path file, YamlConfiguration yaml, String versionKey, String from, String to)
            throws ConfigException, IOException {
        String name = file.getFileName().toString();
        YamlConfiguration untouched = parse(name, bundled(plugin, from));
        YamlConfiguration updated = parse(name, bundled(plugin, to));
        if (Api.has(YamlConfigurationOptions.class, "width", int.class)) {
            updated.options().width(Integer.MAX_VALUE);
        }

        boolean customized = false;
        List<String> dropped = new ArrayList<>();
        for (String key : yaml.getKeys(true)) {
            Object value = yaml.get(key);
            if (yaml.isConfigurationSection(key) || key.equals(versionKey)
                    || Objects.equals(value, untouched.get(key))) {
                continue;
            }
            String current = RENAMED.getOrDefault(key, key);
            if (Objects.equals(value, updated.get(current))) {
                continue;
            }
            if (updated.contains(current) && !updated.isConfigurationSection(current)) {
                updated.set(current, value);
                customized = true;
            } else {
                dropped.add(key);
            }
        }

        String copy = copyName(file);
        Files.copy(file, file.resolveSibling(copy));
        Files.writeString(file, customized ? updated.saveToString() : bundled(plugin, to));
        plugin.getLogger().info(name + " foi atualizado. O anterior está em " + copy + ".");
        if (!dropped.isEmpty()) {
            plugin.getLogger().warning("Opções suas que não existem mais em " + name + ": " + String.join(", ", dropped));
        }
    }

    /** Um arquivo pode ser trocado duas vezes no mesmo segundo: pela versão nova e pelo idioma. */
    private static String copyName(Path file) {
        String start = file.getFileName().toString().replace(".yml", "-antigo-" + COPY_TIME.format(LocalDateTime.now()));
        String name = start + ".yml";
        for (int number = 2; Files.exists(file.resolveSibling(name)); number++) {
            name = start + "-" + number + ".yml";
        }
        return name;
    }

    /** Um arquivo que só existe no jar, porque não é para o administrador mudar. */
    public static YamlConfiguration bundledYaml(Plugin plugin, String name) throws ConfigException {
        return parse(name, bundled(plugin, name));
    }

    private static YamlConfiguration parse(String name, String text) throws ConfigException {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            throw new ConfigException(name + " tem um erro de sintaxe: " + e.getMessage(), e);
        }
        return yaml;
    }

    private static String bundled(Plugin plugin, String name) throws ConfigException {
        try (InputStream in = plugin.getResource(name)) {
            if (in == null) {
                throw new ConfigException(name + " não existe dentro do jar do plugin");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigException("Não foi possível ler o " + name + " do jar", e);
        }
    }
}
