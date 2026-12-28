package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.config.MenuSettings;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Onde um {@link Screen} põe os itens dele. */
final class Canvas {

    static final Consumer<Click> NOTHING = click -> { };

    private final View view;
    private final MenuSettings settings;
    private final MenuSettings.Layout layout;
    private final ItemRenderer renderer;
    private final Map<Integer, ItemStack> items = new HashMap<>();
    private final Map<Integer, Consumer<Click>> actions = new HashMap<>();
    private boolean gone;

    Canvas(View view, MenuSettings settings, ItemRenderer renderer) {
        this.view = view;
        this.settings = settings;
        this.layout = settings.menus().get(view.screen.id());
        this.renderer = renderer;
    }

    Player viewer() {
        return view.player;
    }

    UUID viewerId() {
        return view.player.getUniqueId();
    }

    /** Uma palavra da seção {@code textos}. */
    Component word(String key, TagResolver... placeholders) {
        return MiniMessage.miniMessage().deserialize(settings.texts().getOrDefault(key, key), placeholders);
    }

    /** O que o menu mostra não existe mais: ele volta para o anterior. */
    void gone() {
        gone = true;
    }

    boolean isGone() {
        return gone;
    }

    void label(String key, TagResolver... placeholders) {
        button(key, Look.PLAIN, NOTHING, placeholders);
    }

    void label(String key, Look look, TagResolver... placeholders) {
        button(key, look, NOTHING, placeholders);
    }

    void button(String key, Consumer<Click> action, TagResolver... placeholders) {
        button(key, Look.PLAIN, action, placeholders);
    }

    void button(String key, Look look, Consumer<Click> action, TagResolver... placeholders) {
        MenuSettings.Item item = item(key);
        if (item.slot() >= 0) {
            put(item.slot(), item, look, action, TagResolver.resolver(placeholders));
        }
    }

    private MenuSettings.Item item(String key) {
        MenuSettings.Item item = layout.items().get(key);
        if (item == null) {
            throw new IllegalStateException("menus.yml não tem o item " + view.screen.id() + "." + key);
        }
        return item;
    }

    private void put(int slot, MenuSettings.Item item, Look look, Consumer<Click> action, TagResolver placeholders) {
        items.put(slot, renderer.render(item, look, placeholders));
        actions.put(slot, action);
    }

    /** Uma lista com páginas. Só o que está na página atual é desenhado. */
    <T> void list(Collection<T> all, Function<T, Entry> entry) {
        List<Integer> slots = layout.list();
        int pages = Math.max(1, Math.ceilDiv(all.size(), slots.size()));
        view.page = Math.clamp(view.page, 1, pages);
        Iterator<Integer> free = slots.iterator();
        all.stream().skip((long) (view.page - 1) * slots.size()).limit(slots.size()).map(entry).forEach(e ->
                put(free.next(), item(e.key()), e.look(), e.action(), e.placeholders()));
        if (all.isEmpty() && layout.items().containsKey("vazio")) {
            label("vazio");
        }
        TagResolver numbers = TagResolver.resolver(unparsed("pagina", String.valueOf(view.page)),
                unparsed("paginas", String.valueOf(pages)));
        if (view.page > 1) {
            common("anterior", click -> click.turnTo(view.page - 1), numbers);
        }
        if (view.page < pages) {
            common("proxima", click -> click.turnTo(view.page + 1), numbers);
        }
    }

    /** Um botão que todo menu tem, na última linha. */
    void common(String key, Consumer<Click> action, TagResolver placeholders) {
        MenuSettings.Item item = settings.menus().get(MenuSettings.COMMON).items().get(key);
        if (item.slot() >= 0) {
            put(layout.size() - MenuSettings.COLUMNS + item.slot(), item, Look.PLAIN, action, placeholders);
        }
    }

    /** Passa para o inventário só o que mudou, para os itens não piscarem. */
    void show() {
        common("voltar", Click::back, TagResolver.empty());
        ItemStack background = renderer.render(settings.menus().get(MenuSettings.COMMON).items().get("fundo"), Look.PLAIN,
                TagResolver.empty());
        for (int slot = 0; slot < layout.size(); slot++) {
            ItemStack item = items.getOrDefault(slot, layout.list().contains(slot) ? null : background);
            if (!Objects.equals(item, view.getInventory().getItem(slot))) {
                view.getInventory().setItem(slot, item);
            }
        }
        view.actions.clear();
        view.actions.putAll(actions);
    }
}
