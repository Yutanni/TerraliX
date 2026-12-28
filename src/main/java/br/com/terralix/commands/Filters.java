package br.com.terralix.commands;

import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Filtros digitados como {@code jogador:Ana tempo:2d}. Um valor pode ter espaços: ele vai até o
 * próximo filtro.
 */
final class Filters {

    static final String PAGE = "pagina";

    private final Map<String, String> values;

    private Filters(Map<String, String> values) {
        this.values = values;
    }

    /** @return vazio se há algo que não é um dos filtros de {@code keys} */
    static Optional<Filters> parse(String text, Collection<String> keys) {
        Map<String, String> values = new LinkedHashMap<>();
        String current = null;
        for (String word : text.strip().split("\\s+")) {
            int colon = word.indexOf(':');
            String key = colon < 0 ? "" : word.substring(0, colon).toLowerCase(Locale.ROOT);
            if (keys.contains(key) || key.equals(PAGE)) {
                current = key;
                values.put(key, word.substring(colon + 1));
            } else if (current != null) {
                values.merge(current, word, (old, next) -> (old + " " + next).strip());
            } else if (!word.isEmpty()) {
                return Optional.empty();
            }
        }
        values.values().removeIf(String::isEmpty);
        return Optional.of(new Filters(values));
    }

    Optional<String> get(String key) {
        return Optional.ofNullable(values.get(key));
    }

    int page() {
        try {
            return Math.max(1, Integer.parseInt(values.getOrDefault(PAGE, "1")));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** Os mesmos filtros em outra página, como seriam digitados. */
    String atPage(int page) {
        Map<String, String> changed = new LinkedHashMap<>(values);
        changed.put(PAGE, String.valueOf(page));
        return changed.entrySet().stream().map(entry -> entry.getKey() + ":" + entry.getValue())
                .collect(Collectors.joining(" "));
    }

    /** Um argumento que sugere os filtros que ainda não foram digitados e os valores de cada um. */
    static RequiredArgumentBuilder<CommandSourceStack, String> argument(
            Collection<String> keys, Function<String, Collection<String>> options) {
        return Commands.argument("filtros", greedyString()).suggests((context, builder) -> {
            String typed = builder.getRemaining();
            int start = typed.lastIndexOf(' ') + 1;
            String word = typed.substring(start);
            SuggestionsBuilder here = builder.createOffset(builder.getStart() + start);
            int colon = word.indexOf(':');
            Stream<String> suggestions = colon < 0
                    ? keys.stream().filter(key -> !typed.contains(key + ":")).map(key -> key + ":")
                    : options.apply(word.substring(0, colon)).stream().map(value -> word.substring(0, colon + 1) + value);
            suggestions.filter(option -> CommandSupport.startsWith(option, word)).forEach(here::suggest);
            return here.buildFuture();
        });
    }
}
