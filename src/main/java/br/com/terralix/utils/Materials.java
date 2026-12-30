package br.com.terralix.utils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** Acha blocos e itens pelo nome, porque cada versão do jogo tem os seus. */
public final class Materials {

    /** Nome atual de cada item e o que usar no lugar dele nas versões que não o têm. */
    private static final Properties OLDER = read("/materiais-antigos.properties");
    private static final Set<Material> AIR = matching("(CAVE_|VOID_)?AIR");

    private Materials() {
    }

    /** Os materiais desta versão com o nome no formato de uma expressão regular. */
    public static Set<Material> matching(String names) {
        Pattern pattern = Pattern.compile(names);
        Set<Material> found = EnumSet.noneOf(Material.class);
        Arrays.stream(Material.values()).filter(type -> pattern.matcher(type.name()).matches()).forEach(found::add);
        return Collections.unmodifiableSet(found);
    }

    public static boolean isAir(Material type) {
        return AIR.contains(type);
    }

    /** O item com o nome atual, ou o mais parecido que esta versão tem; {@code null} se o nome não existe. */
    @SuppressWarnings("deprecation")
    public static @Nullable ItemStack item(@Nullable String name) {
        if (name == null) {
            return null;
        }
        Material type = Material.matchMaterial(name);
        if (type != null) {
            return Api.FLATTENED && !type.isItem() ? null : new ItemStack(type);
        }
        for (String older : OLDER.getProperty(name.toUpperCase(Locale.ROOT), "").split(",")) {
            String[] parts = older.strip().split(":");
            Material found = Material.getMaterial(parts[0]);
            if (found != null) {
                // Antes da 1.13, a variação ia no lugar do desgaste.
                return new ItemStack(found, 1, parts.length > 1 ? Short.parseShort(parts[1]) : 0);
            }
        }
        return null;
    }

    /** O material de um texto do registro de blocos, como {@code minecraft:oak_log[axis=y]} ou {@code LOG:4}. */
    public static @Nullable Material ofBlock(String text) {
        String name = text.startsWith("minecraft:") ? text.substring("minecraft:".length()) : text;
        return Material.getMaterial(name.split("[\\[:]", 2)[0].toUpperCase(Locale.ROOT));
    }

    private static Properties read(String resource) {
        Properties read = new Properties();
        try (InputStream input = Materials.class.getResourceAsStream(resource)) {
            read.load(new java.io.InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return read;
    }
}
