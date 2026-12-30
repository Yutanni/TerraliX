package br.com.terralix.gui;

import java.util.UUID;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * O que muda na aparência de um item conforme o que ele representa.
 *
 * @param icon toma o lugar do ícone do menus.yml
 * @param head de quem é a cabeça, se o ícone for uma
 * @param text entra nas linhas com {@code <texto>}, quebrado para caber na tela; sem texto, a linha some
 */
record Look(@Nullable ItemStack icon, @Nullable UUID head, boolean glowing, String text) {

    static final Look PLAIN = new Look(null, null, false, "");

    static Look head(UUID player) {
        return new Look(null, player, false, "");
    }

    static Look text(@Nullable String text) {
        return new Look(null, null, false, text == null ? "" : text);
    }

    static Look glowing(boolean glowing) {
        return new Look(null, null, glowing, "");
    }

    Look withIcon(@Nullable ItemStack newIcon) {
        return new Look(newIcon, head, glowing, text);
    }

    Look withText(@Nullable String newText) {
        return new Look(icon, head, glowing, newText == null ? "" : newText);
    }
}
