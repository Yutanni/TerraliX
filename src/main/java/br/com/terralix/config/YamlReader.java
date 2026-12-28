package br.com.terralix.config;

import br.com.terralix.permissions.ClaimRole;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

/** Lê valores de um arquivo e junta os problemas, para mostrar todos de uma vez. */
final class YamlReader {

    private static final String UNLIMITED_WORD = "ilimitado";

    private final Configuration yaml;
    private final List<String> problems;

    YamlReader(Configuration yaml) {
        this(yaml, new ArrayList<>());
    }

    YamlReader(Configuration yaml, List<String> problems) {
        this.yaml = yaml;
        this.problems = problems;
    }

    List<String> problems() {
        return problems;
    }

    /** Um texto que não pode faltar. */
    String text(String path) {
        String value = yaml.getString(path);
        if (value == null || value.isBlank()) {
            problems.add(path + " não pode ficar vazio");
        }
        return value == null ? "" : value;
    }

    boolean bool(String path) {
        if (!yaml.isBoolean(path)) {
            problems.add(path + " deve ser true ou false");
        }
        return yaml.getBoolean(path);
    }

    int integer(String path, int min, int max) {
        if (yaml.isInt(path)) {
            int value = yaml.getInt(path);
            if (value >= min && value <= max) {
                return value;
            }
        }
        problems.add(path + " deve ser um número inteiro de " + min + " a " + max);
        return min;
    }

    /** Um número inteiro ou a palavra que tira o limite. */
    int maximum(String path, int min, int max) {
        if (UNLIMITED_WORD.equalsIgnoreCase(yaml.getString(path))) {
            return Settings.Level.UNLIMITED;
        }
        if (yaml.isString(path)) {
            problems.add(path + " deve ser um número inteiro de " + min + " a " + max + " ou " + UNLIMITED_WORD);
            return min;
        }
        return integer(path, min, max);
    }

    /** Um cargo do terreno, menos o de visitante. */
    ClaimRole role(String path) {
        ClaimRole role = ClaimRole.byId(text(path)).filter(found -> found != ClaimRole.VISITOR).orElse(null);
        if (role == null) {
            problems.add(path + " deve ser membro, construtor, moderador, administrador ou dono");
            return ClaimRole.OWNER;
        }
        return role;
    }

    /** Um valor em dinheiro, com ou sem centavos. */
    double money(String path) {
        double value = yaml.getDouble(path);
        if ((yaml.isInt(path) || yaml.isLong(path) || yaml.isDouble(path)) && value >= 0 && value <= 1e12) {
            return value;
        }
        problems.add(path + " deve ser um valor a partir de 0, como 500 ou 49.90");
        return 0;
    }

    /** Uma seção em que cada chave é um número e cada valor, um texto. */
    NavigableMap<Integer, String> numbered(String path) {
        NavigableMap<Integer, String> values = new TreeMap<>();
        section(path).forEach((key, value) -> {
            try {
                values.put(Integer.parseInt(key), value);
            } catch (NumberFormatException e) {
                problems.add(path + "." + key + " deve começar com um número inteiro");
            }
        });
        return values;
    }

    /** Uma seção em que cada chave é uma palavra que os jogadores digitam. Precisa ter ao menos uma. */
    Map<String, String> named(String path) {
        Map<String, String> values = section(path);
        for (String key : values.keySet()) {
            if (!key.matches("[a-z0-9_-]{1,24}")) {
                problems.add(path + "." + key + " deve ter só letras minúsculas sem acento, números e hífens");
            }
        }
        if (values.isEmpty()) {
            problems.add(path + " precisa de ao menos uma linha");
        }
        return values;
    }

    private Map<String, String> section(String path) {
        Map<String, String> values = new LinkedHashMap<>();
        // Um arquivo que define a seção não herda as linhas do original.
        Configuration source = yaml.isSet(path) || yaml.getDefaults() == null ? yaml : yaml.getDefaults();
        ConfigurationSection section = source.getConfigurationSection(path);
        for (String key : section == null ? Set.<String>of() : section.getKeys(false)) {
            values.put(key, section.getString(key, ""));
        }
        return values;
    }

    Duration seconds(String path, int min, int max) {
        return Duration.ofSeconds(integer(path, min, max));
    }

    List<String> texts(String path) {
        if (!yaml.isList(path)) {
            problems.add(path + " deve ser uma lista, como [a, b]");
        }
        return yaml.getStringList(path);
    }
}
