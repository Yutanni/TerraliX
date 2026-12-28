package br.com.terralix.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/** O que um tipo de clique faz, como a descrição do item explica: "Clique direito: apagar". */
record Touch(ClickType type, String text) {

    private static final Map<String, ClickType> WORDS = Map.of("clique", ClickType.LEFT, "clique-direito", ClickType.RIGHT,
            "clique-shift", ClickType.SHIFT_LEFT);

    /** @param texts a seção {@code textos}, com o nome de cada tipo de clique */
    static List<Touch> of(ItemStack item, Map<String, String> texts) {
        Map<String, ClickType> names = new LinkedHashMap<>();
        // Os nomes maiores vêm antes: "Clique direito" também começa com "Clique".
        WORDS.entrySet().stream().filter(word -> texts.containsKey(word.getKey()))
                .sorted((a, b) -> texts.get(b.getKey()).length() - texts.get(a.getKey()).length())
                .forEach(word -> names.put(texts.get(word.getKey()), word.getValue()));
        if (names.isEmpty() || !item.hasItemMeta() || item.getItemMeta().lore() == null) {
            return List.of();
        }
        String any = names.keySet().stream().map(Pattern::quote).collect(Collectors.joining("|", "(", ")"));
        Pattern pattern = Pattern.compile(any + ": (.+?)(?=\\.? " + any + ": |$)");
        List<Touch> found = new ArrayList<>();
        item.getItemMeta().lore().forEach(line -> {
            Matcher matcher = pattern.matcher(PlainTextComponentSerializer.plainText().serialize(line));
            while (matcher.find()) {
                String text = matcher.group(2);
                found.add(new Touch(names.get(matcher.group(1)), Character.toUpperCase(text.charAt(0)) + text.substring(1)));
            }
        });
        return found;
    }
}
