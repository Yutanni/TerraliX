package br.com.terralix.utils;

import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** A mão principal. Na 1.8 o jogador só tinha uma. */
public final class Hands {

    private static final boolean TWO = Api.has(PlayerInteractEvent.class, "getHand");

    private Hands() {
    }

    /** O mesmo clique chega uma vez por mão. */
    public static boolean isMain(PlayerInteractEvent event) {
        return !TWO || event.getHand() == EquipmentSlot.HAND;
    }

    @SuppressWarnings("deprecation")
    public static ItemStack main(Player player) {
        return TWO ? player.getInventory().getItemInMainHand() : player.getItemInHand();
    }
}
