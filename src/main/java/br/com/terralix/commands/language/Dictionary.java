package br.com.terralix.commands.language;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/** As palavras dos comandos em outro idioma. O original é sempre o português. */
final class Dictionary {

    private final Map<String, String> commands;
    private final Map<String, String> words;
    private final Map<String, String> originals = new HashMap<>();
    private final Map<String, String> explanations;
    private final Set<String> knownArguments;
    private final Set<String> freeFilters;

    Dictionary(YamlConfiguration yaml) {
        commands = read(yaml, "comandos");
        words = read(yaml, "palavras");
        explanations = read(yaml, "explicacoes");
        words.forEach((original, translated) -> {
            String other = originals.put(translated, original);
            if (other != null) {
                throw new IllegalArgumentException("A palavra " + translated + " traduz " + other + " e " + original);
            }
        });
        knownArguments = Set.copyOf(yaml.getStringList("argumentos"));
        freeFilters = Set.copyOf(yaml.getStringList("filtros-livres"));
    }

    private static Map<String, String> read(YamlConfiguration yaml, String section) {
        Map<String, String> found = new HashMap<>();
        ConfigurationSection values = yaml.getConfigurationSection(section);
        if (values != null) {
            values.getKeys(false).forEach(key -> found.put(key, values.getString(key)));
        }
        return found;
    }

    /** @param parent o nome original do comando de que {@code name} faz parte, ou vazio */
    String command(String parent, String name) {
        String translated = commands.getOrDefault(parent + " " + name, commands.get(name));
        if (translated == null) {
            throw new IllegalArgumentException("Falta traduzir o comando \"" + parent + " " + name + "\"");
        }
        return translated;
    }

    /** Se os valores deste argumento são palavras do plugin, e não um texto do jogador. */
    boolean isKnown(String argument) {
        return knownArguments.contains(argument);
    }

    /** Uma palavra do plugin; o que não for uma volta igual. */
    String word(String original) {
        return words.getOrDefault(original.toLowerCase(Locale.ROOT), original);
    }

    /** Traduz os valores de um argumento conhecido, inclusive filtros como {@code acao:quebrar}. */
    String translate(String text) {
        return convert(text, words, freeFilters::contains);
    }

    /** O contrário de {@link #translate}. */
    String restore(String text) {
        return convert(text, originals, filter -> freeFilters.contains(originals.getOrDefault(filter, filter)));
    }

    private static String convert(String text, Map<String, String> words, java.util.function.Predicate<String> isFree) {
        StringBuilder converted = new StringBuilder();
        boolean free = false;
        for (String part : List.of(text.split(" ", -1))) {
            if (!converted.isEmpty()) {
                converted.append(' ');
            }
            int colon = part.indexOf(':');
            if (colon >= 0) {
                String filter = part.substring(0, colon).toLowerCase(Locale.ROOT);
                free = isFree.test(filter);
                converted.append(words.getOrDefault(filter, filter)).append(':');
                part = part.substring(colon + 1);
            }
            converted.append(free ? part : words.getOrDefault(part.toLowerCase(Locale.ROOT), part));
        }
        return converted.toString();
    }

    /** O que há dentro de {@code <>} ou {@code []} na explicação de um comando, como {@code sim|nao}. */
    String explain(String original) {
        StringBuilder explained = new StringBuilder();
        for (String option : original.split("\\|")) {
            explained.append(explained.isEmpty() ? "" : "|");
            int colon = option.indexOf(':');
            explained.append(colon < 0 ? explainWord(option)
                    : word(option.substring(0, colon)) + ":" + explainWord(option.substring(colon + 1)));
        }
        return explained.toString();
    }

    private String explainWord(String original) {
        String known = explanations.get(original);
        return known == null ? translate(original) : known;
    }
}
