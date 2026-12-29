package br.com.terralix.claims.selection;

import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.platform.Platform;
import br.com.terralix.utils.Items;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jspecify.annotations.Nullable;

/** A Pá de Proteção: qualquer item do tipo configurado marca cantos, e /proteger entrega um. */
public final class ProtectionTool {

    public enum Delivery { GIVEN, ALREADY_HAS, INVENTORY_FULL, TOO_SOON }

    /** O item vira pepita na fornalha: o intervalo impede usar /proteger para fabricar ouro. */
    private static final Duration INTERVAL = Duration.ofMinutes(1);

    private final Map<UUID, Long> lastDelivery = new HashMap<>();
    private final Supplier<Settings> settings;
    private final Supplier<Messages> messages;

    public ProtectionTool(Supplier<Settings> settings, Supplier<Messages> messages) {
        this.settings = settings;
        this.messages = messages;
    }

    public boolean matches(@Nullable ItemStack item) {
        return item != null && item.getType() == settings.get().claims().tool();
    }

    public Delivery giveTo(Player player) {
        if (player.getInventory().contains(settings.get().claims().tool())) {
            return Delivery.ALREADY_HAS;
        }
        long now = System.nanoTime();
        lastDelivery.values().removeIf(last -> now - last >= INTERVAL.toNanos());
        if (lastDelivery.containsKey(player.getUniqueId())) {
            return Delivery.TOO_SOON;
        }
        if (!player.getInventory().addItem(create()).isEmpty()) {
            return Delivery.INVENTORY_FULL;
        }
        lastDelivery.put(player.getUniqueId(), now);
        return Delivery.GIVEN;
    }

    private ItemStack create() {
        ItemStack item = new ItemStack(settings.get().claims().tool());
        Items.edit(item, ItemMeta.class, meta -> Platform.current().describe(meta, text("ferramenta.nome"),
                List.of(text("ferramenta.descricao"))));
        return item;
    }

    /** O jogo escreve nomes e descrições de itens em itálico, a não ser que o texto diga o contrário. */
    private Component text(String key) {
        return messages.get().get(key).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
