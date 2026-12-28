package br.com.terralix.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Os avisos do console no idioma do servidor. O código escreve sempre em português, e a tradução
 * acontece na saída: um aviso sem tradução continua legível em vez de sumir.
 */
public final class ConsoleText {

    /** Para antes de o idioma ser conhecido. */
    public static final ConsoleText UNTRANSLATED = new ConsoleText();

    /** O que muda em um modelo, como em {@code "O lugar de {0} não foi gravado."}. */
    private static final Pattern PART = Pattern.compile("\\{(\\d+)}");
    /** Os problemas de um arquivo chegam juntos em uma linha só. */
    private static final String SEPARATOR = "; ";

    private record Template(Pattern original, String translated) {

        static Template of(String original, String translated) {
            StringBuilder regex = new StringBuilder();
            Matcher parts = PART.matcher(original);
            int end = 0;
            while (parts.find()) {
                regex.append(Pattern.quote(original.substring(end, parts.start()))).append("(.+?)");
                end = parts.end();
            }
            return new Template(Pattern.compile(regex.append(Pattern.quote(original.substring(end))).toString(), Pattern.DOTALL),
                    translated);
        }
    }

    private final List<Template> templates = new ArrayList<>();

    private ConsoleText() {
    }

    /** Os avisos do idioma em uso. Em português não há o que traduzir. */
    public static ConsoleText load(Plugin plugin) throws ConfigException {
        ConsoleText text = new ConsoleText();
        if (Language.current() != Language.PORTUGUESE) {
            text.read(YamlFiles.bundledYaml(plugin, Language.current().file("console.yml")));
        }
        return text;
    }

    private void read(YamlConfiguration yaml) {
        for (Map<?, ?> entry : yaml.getMapList("avisos")) {
            templates.add(Template.of(String.valueOf(entry.get("pt")), String.valueOf(entry.get("en"))));
        }
        // O modelo com mais texto fixo vem antes, porque os outros também podem combinar com o aviso.
        templates.sort((a, b) -> Integer.compare(b.original().pattern().length(), a.original().pattern().length()));
    }

    /** Traduz tudo o que passar por {@code logger}. */
    public void install(Logger logger) {
        logger.setFilter(templates.isEmpty() ? null : this::translate);
    }

    private boolean translate(LogRecord record) {
        if (record.getMessage() != null) {
            record.setMessage(translate(record.getMessage()));
        }
        return true;
    }

    public String translate(String original) {
        for (Template template : templates) {
            Matcher parts = template.original().matcher(original);
            if (parts.matches()) {
                return PART.matcher(template.translated()).replaceAll(part ->
                        Matcher.quoteReplacement(translate(parts.group(Integer.parseInt(part.group(1)) + 1))));
            }
        }
        return original.contains(SEPARATOR)
                ? Stream.of(original.split(SEPARATOR)).map(this::translate).collect(Collectors.joining(SEPARATOR)) : original;
    }
}
