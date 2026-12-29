package br.com.terralix.gui;

import br.com.terralix.platform.Platform;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

/** Um menu aberto por um jogador. O inventário aponta para ele, e é assim que os cliques são reconhecidos. */
final class View implements InventoryHolder {

    final Player player;
    final Screen screen;
    /** O menu de onde o jogador veio. */
    final @Nullable View previous;
    final Component title;
    final Map<Integer, Consumer<Click>> actions = new HashMap<>();
    private final Inventory inventory;

    int page = 1;
    /** Tick em que foi desenhado, na contagem do {@link MenuService}. */
    long drawnAt;

    View(Player player, Screen screen, @Nullable View previous, int size, Component title) {
        this.player = player;
        this.screen = screen;
        this.previous = previous;
        this.title = title;
        this.inventory = Platform.current().inventory(this, size, title);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
