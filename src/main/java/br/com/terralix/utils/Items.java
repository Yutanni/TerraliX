package br.com.terralix.utils;

import java.util.function.Consumer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Atalhos para itens que só o Paper tem prontos. */
public final class Items {

    private Items() {
    }

    /** Muda nome, descrição e outros dados. Não faz nada se o item não tiver dados desse tipo. */
    public static <M extends ItemMeta> void edit(ItemStack item, Class<M> type, Consumer<M> change) {
        ItemMeta meta = item.getItemMeta();
        if (type.isInstance(meta)) {
            change.accept(type.cast(meta));
            item.setItemMeta(meta);
        }
    }

    public static boolean isEmpty(ItemStack item) {
        return item.getType().isAir() || item.getAmount() <= 0;
    }

    /** Uma cópia com outra quantidade. */
    public static ItemStack withAmount(ItemStack item, int amount) {
        ItemStack copy = item.clone();
        copy.setAmount(amount);
        return copy;
    }
}
