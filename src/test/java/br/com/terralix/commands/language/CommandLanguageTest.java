package br.com.terralix.commands.language;

import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestion;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CommandLanguageTest {

    private final List<String> executed = new ArrayList<>();
    private final CommandDispatcher<String> english = new CommandDispatcher<>();
    private CommandLanguage<String> language;

    @BeforeEach
    void register() {
        language = new CommandLanguage<>(dictionary(), List.of(tree().build()));
        language.commands().forEach(english.getRoot()::addChild);
    }

    @Test
    void umComandoSemTraducaoNaoPassaDespercebido() {
        CommandLanguage<String> incomplete = new CommandLanguage<>(dictionary(),
                List.of(tree().then(literal("inventado")).build()));
        assertThrows(IllegalArgumentException.class, incomplete::commands);
    }

    @Test
    void oComandoEmInglesExecutaOOriginal() throws Exception {
        for (String typed : List.of("claim", "claim color light-blue", "claim expand 5 north", "claim name Yes, blue house",
                "claim logs player:Red action:break time:2h")) {
            english.execute(typed, "alguém");
        }
        assertEquals(List.of("terreno", "terreno cor azul-claro", "terreno expandir 5 norte", "terreno nome Yes, blue house",
                "terreno logs jogador:Red acao:quebrar tempo:2h"), executed);
    }

    @Test
    void asSugestoesAparecemEmIngles() throws Exception {
        assertEquals(List.of("blue", "light-blue", "red"), suggestions("claim color "));
        assertEquals(List.of("light-blue"), suggestions("claim color li"));
        assertEquals(List.of("action:break", "action:chest"), suggestions("claim logs player:Ana act"));
    }

    @Test
    void explicaOsComandosEmIngles() {
        assertEquals("/claim color <color>", language.translate("/terreno cor <cor>"));
        assertEquals("claim color blue", language.translate("terreno cor azul"));
        assertEquals("/claim name Casa azul", language.translate("/terreno nome Casa azul"));
        assertEquals("/claim logs [player:name] [action:type]", language.translate("/terreno logs [jogador:nome] [acao:tipo]"));
        assertEquals("/claim expand <blocks> [direction]", language.translate("/terreno expandir <blocos> [direção]"));
        assertEquals("/outro cor azul", language.translate("/outro cor azul"));
        assertEquals("/claim color blue", language.translate("/claim color blue"));
    }

    @Test
    void nenhumaPalavraTemDoisSentidos() {
        // Um valor que já está em inglês não pode virar outra coisa se for traduzido de novo.
        ConfigurationSection words = dictionary().getConfigurationSection("palavras");
        for (String original : words.getKeys(false)) {
            String translated = words.getString(original);
            assertEquals(translated, words.getString(translated, translated), original);
        }
    }

    private LiteralArgumentBuilder<String> tree() {
        return literal("terreno").executes(done())
                .then(literal("cor").then(argument("cor", word(), "azul", "azul-claro", "vermelho")))
                .then(literal("nome").then(argument("nome", greedyString())))
                .then(literal("logs").then(argument("filtros", greedyString(), "acao:quebrar", "acao:bau", "tempo:")))
                .then(literal("expandir").then(argument("blocos", integer())
                        .then(argument("direcao", word(), "norte", "sul"))));
    }

    private List<String> suggestions(String typed) throws Exception {
        return english.getCompletionSuggestions(english.parse(typed, "alguém")).get().getList().stream()
                .map(Suggestion::getText).toList();
    }

    private Command<String> done() {
        return context -> {
            executed.add(context.getInput());
            return Command.SINGLE_SUCCESS;
        };
    }

    private static LiteralArgumentBuilder<String> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private <T> RequiredArgumentBuilder<String, T> argument(String name, ArgumentType<T> type, String... options) {
        RequiredArgumentBuilder<String, T> argument = RequiredArgumentBuilder.<String, T>argument(name, type).executes(done());
        return options.length == 0 ? argument : argument.suggests((context, builder) -> {
            var here = builder.createOffset(builder.getStart() + builder.getRemaining().lastIndexOf(' ') + 1);
            List.of(options).stream().filter(option -> option.startsWith(here.getRemaining())).forEach(here::suggest);
            return here.buildFuture();
        });
    }

    private static YamlConfiguration dictionary() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                CommandLanguageTest.class.getResourceAsStream("/en/commands.yml"), StandardCharsets.UTF_8));
    }
}
