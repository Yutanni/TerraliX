package br.com.terralix.commands.language;

import br.com.terralix.config.CommandNames;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Os comandos do plugin em outro idioma. Cada comando traduzido só monta o comando original em
 * português e o executa, então os dois nunca se comportam de jeitos diferentes.
 *
 * @param <S> quem usa o comando
 */
public final class CommandLanguage<S> implements CommandNames {

    /** Uma parte de um comando ou de sua explicação: {@code <1 a 5>}, {@code [texto]} ou uma palavra. */
    private static final Pattern PART = Pattern.compile("<[^>]*>|\\[[^\\]]*\\]|\\S+");

    private final Dictionary dictionary;
    private final CommandDispatcher<S> originals = new CommandDispatcher<>();

    public CommandLanguage(YamlConfiguration dictionary, Collection<LiteralCommandNode<S>> commands) {
        this.dictionary = new Dictionary(dictionary);
        commands.forEach(originals.getRoot()::addChild);
    }

    public List<LiteralCommandNode<S>> commands() {
        return originals.getRoot().getChildren().stream()
                .map(node -> (LiteralCommandNode<S>) copy(node, "", context -> "").build()).toList();
    }

    /** @param path monta o comando original até o pai de {@code node}, com um espaço no fim */
    private ArgumentBuilder<S, ?> copy(CommandNode<S> node, String parent, Function<CommandContext<S>, String> path) {
        ArgumentBuilder<S, ?> copy;
        Function<CommandContext<S>, String> here;
        if (node instanceof ArgumentCommandNode<S, ?> argument) {
            boolean known = dictionary.isKnown(node.getName());
            copy = argument(argument, known);
            here = context -> path.apply(context) + typed(context, node.getName(), known);
        } else {
            copy = LiteralArgumentBuilder.literal(dictionary.command(parent, node.getName()));
            here = context -> path.apply(context) + node.getName();
        }
        copy.requires(node.getRequirement());
        if (node.getCommand() != null) {
            copy.executes(context -> originals.execute(here.apply(context), context.getSource()));
        }
        node.getChildren().forEach(child -> copy.then(copy(child, node.getName(), context -> here.apply(context) + " ")));
        return copy;
    }

    private <T> RequiredArgumentBuilder<S, T> argument(ArgumentCommandNode<S, T> node, boolean known) {
        RequiredArgumentBuilder<S, T> copy = RequiredArgumentBuilder.argument(node.getName(), node.getType());
        SuggestionProvider<S> suggestions = node.getCustomSuggestions();
        return suggestions == null ? copy : copy.suggests(known ? translated(suggestions) : suggestions);
    }

    private String typed(CommandContext<S> context, String argument, boolean known) {
        Object value = context.getArgument(argument, Object.class);
        // Um número grande não pode virar 1.0E7, que o comando original não entende.
        String text = value instanceof Double number ? BigDecimal.valueOf(number).toPlainString() : String.valueOf(value);
        return known ? dictionary.restore(text) : text;
    }

    /** Pede todas as opções da última palavra em português e mostra as que combinam em inglês. */
    private SuggestionProvider<S> translated(SuggestionProvider<S> original) {
        return (context, builder) -> {
            String typed = builder.getRemaining();
            int start = typed.lastIndexOf(' ') + 1;
            String word = typed.substring(start);
            int colon = word.indexOf(':');
            String before = dictionary.restore(typed.substring(0, start))
                    + (colon < 0 ? "" : dictionary.restore(word.substring(0, colon + 1)));
            SuggestionsBuilder here = builder.createOffset(builder.getStart() + start);
            return original.getSuggestions(context, new SuggestionsBuilder(
                    builder.getInput().substring(0, builder.getStart()) + before, builder.getStart())).thenApply(found -> {
                        found.getList().stream().map(option -> dictionary.translate(option.getText()))
                                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(word.toLowerCase(Locale.ROOT)))
                                .forEach(here::suggest);
                        return here.build();
                    });
        };
    }

    @Override
    public String word(String original) {
        return dictionary.word(original);
    }

    /**
     * Traduz um comando em português ou a explicação de um, como {@code /terreno cor <cor>}. O que
     * o jogador escreveu e o que não é comando do plugin voltam iguais.
     */
    @Override
    public String translate(String text) {
        if (text.contains(" | ")) {
            return Stream.of(text.split(" \\| ")).map(this::translate).collect(Collectors.joining(" | "));
        }
        String slash = text.startsWith("/") ? "/" : "";
        String command = text.substring(slash.length());
        StringBuilder translated = new StringBuilder(slash);
        CommandNode<S> node = originals.getRoot();
        Matcher parts = PART.matcher(command);
        int end = 0;
        while (parts.find()) {
            translated.append(command, end, parts.start());
            end = parts.end();
            String part = parts.group();
            Optional<CommandNode<S>> literal = literal(node, part);
            if (literal.isPresent()) {
                translated.append(translateLiterals(node, part));
                node = literal.get();
                continue;
            }
            Optional<CommandNode<S>> argument = argument(node);
            if (isExplanation(part)) {
                translated.append(part.charAt(0)).append(dictionary.explain(part.substring(1, part.length() - 1)))
                        .append(part.charAt(part.length() - 1));
            } else if (argument.isEmpty()) {
                return translated.append(command.substring(parts.start())).toString();
            } else if (((ArgumentCommandNode<S, ?>) argument.get()).getType() instanceof StringArgumentType type
                    && type.getType() == StringArgumentType.StringType.GREEDY_PHRASE) {
                String rest = command.substring(parts.start());
                return translated.append(known(argument.get()) ? dictionary.translate(rest) : rest).toString();
            } else {
                translated.append(known(argument.get()) ? dictionary.translate(part) : part);
            }
            node = argument.orElse(node);
        }
        return translated.append(command.substring(end)).toString();
    }

    private boolean known(CommandNode<S> argument) {
        return dictionary.isKnown(argument.getName());
    }

    private static boolean isExplanation(String part) {
        return part.length() > 2 && (part.startsWith("<") && part.endsWith(">") || part.startsWith("[") && part.endsWith("]"));
    }

    /** A parte pode citar mais de um comando, como {@code adicionar|remover}. O primeiro diz o que vem depois. */
    private Optional<CommandNode<S>> literal(CommandNode<S> parent, String part) {
        return Optional.ofNullable(parent.getChild(part.split("\\|")[0])).filter(LiteralCommandNode.class::isInstance);
    }

    private String translateLiterals(CommandNode<S> parent, String part) {
        return Stream.of(part.split("\\|")).map(name -> dictionary.command(parent.getName(), name))
                .collect(Collectors.joining("|"));
    }

    private Optional<CommandNode<S>> argument(CommandNode<S> parent) {
        return parent.getChildren().stream().filter(ArgumentCommandNode.class::isInstance).findFirst();
    }
}
