package br.com.terralix.config;

import br.com.terralix.utils.Materials;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

/**
 * O arquivo {@code menus.yml}.
 *
 * @param texts palavras que os menus usam em mais de um lugar, como "ligado"
 */
public record MenuSettings(Duration refresh, Map<String, Layout> menus, Map<String, String> texts) {

    /** A seção com os botões que todo menu tem. */
    public static final String COMMON = "comum";

    public static final int COLUMNS = 9;

    /**
     * Um menu.
     *
     * @param list posições em que uma lista aparece, em ordem
     */
    public record Layout(String title, int rows, List<Integer> list, Map<String, Item> items) {

        public int size() {
            return rows * COLUMNS;
        }
    }

    /**
     * Um item. Nos botões comuns, a posição é a coluna na última linha.
     *
     * @param slot de 0 em diante, ou -1 se o item não tem um lugar próprio
     */
    public record Item(int slot, ItemStack icon, String name, List<String> lore, boolean glowing) {
    }

    private static final Pattern RANGE = Pattern.compile("(\\d+)(?:-(\\d+))?");

    public MenuSettings {
        menus = Map.copyOf(menus);
        texts = Map.copyOf(texts);
    }

    /** @throws ConfigException com todos os problemas de uma vez */
    public static MenuSettings from(Configuration yaml) throws ConfigException {
        YamlReader read = new YamlReader(yaml);
        Duration refresh = read.seconds("atualizar-segundos", 1, 60);
        Configuration original = yaml.getDefaults() == null ? yaml : yaml.getDefaults();
        Map<String, Layout> menus = new HashMap<>();
        for (String id : keys(original, "menus")) {
            menus.put(id, layout(read, yaml, original, "menus." + id));
        }
        menus.put(COMMON, new Layout("", 1, List.of(), items(read, yaml, original, COMMON, COLUMNS)));
        Map<String, String> texts = new HashMap<>();
        keys(original, "textos").forEach(key -> texts.put(key, yaml.getString("textos." + key, "")));
        if (!read.problems().isEmpty()) {
            throw new ConfigException("menus.yml: " + String.join("; ", read.problems()));
        }
        return new MenuSettings(refresh, menus, texts);
    }

    private static Set<String> keys(Configuration yaml, String path) {
        ConfigurationSection section = yaml.getConfigurationSection(path);
        return section == null ? Set.of() : section.getKeys(false);
    }

    private static Layout layout(YamlReader read, Configuration yaml, Configuration original, String path) {
        int rows = read.integer(path + ".linhas", 1, 6);
        int size = rows * COLUMNS;
        return new Layout(yaml.getString(path + ".titulo", ""), rows,
                original.contains(path + ".lista") ? slots(read, yaml, path + ".lista", size) : List.of(),
                items(read, yaml, original, path + ".itens", size));
    }

    private static List<Integer> slots(YamlReader read, Configuration yaml, String path, int size) {
        List<Integer> slots = new ArrayList<>();
        for (String part : yaml.getString(path, "").split(",")) {
            Matcher range = RANGE.matcher(part.strip());
            int from = range.matches() ? Integer.parseInt(range.group(1)) : 0;
            int to = range.matches() && range.group(2) != null ? Integer.parseInt(range.group(2)) : from;
            if (from < 1 || to > size || from > to) {
                read.problems().add(path + " deve ter posições de 1 a " + size + ", como 11-17, 20-26");
                return List.of(0);
            }
            IntStream.rangeClosed(from - 1, to - 1).forEach(slots::add);
        }
        return List.copyOf(slots);
    }

    private static Map<String, Item> items(YamlReader read, Configuration yaml, Configuration original, String path,
                                           int size) {
        Map<String, Item> items = new HashMap<>();
        for (String key : keys(original, path)) {
            String item = path + "." + key;
            // Zero esconde o item. Os que fazem parte de uma lista não têm posição.
            int slot = original.contains(item + ".posicao") ? read.integer(item + ".posicao", 0, size) - 1 : -1;
            ItemStack icon = Materials.item(yaml.getString(item + ".icone"));
            if (icon == null) {
                read.problems().add(item + ".icone não é um item do jogo");
                icon = new ItemStack(Material.STONE);
            }
            items.put(key, new Item(slot, icon, yaml.getString(item + ".nome", ""), yaml.getStringList(item + ".descricao"),
                    yaml.getBoolean(item + ".brilho")));
        }
        return Map.copyOf(items);
    }
}
