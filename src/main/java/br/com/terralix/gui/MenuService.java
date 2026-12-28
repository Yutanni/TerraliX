package br.com.terralix.gui;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.config.MenuSettings;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.players.BedrockPlayers;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Abre, atualiza e protege os menus. Nada do que está em um menu pode sair dele, e nada do jogador
 * pode entrar.
 */
public final class MenuService implements Listener {

    public static final String MODULE = "menus";

    private static final Duration AFTER_COMMAND = Duration.ofMillis(200);
    private static final Duration ANSWER_TIME = Duration.ofMinutes(1);
    /** Dois cliques mais rápidos do que isto são um engano ou um programa. */
    private static final long CLICK_INTERVAL = Duration.ofMillis(120).toNanos();
    private static final Duration NEXT_TICK = Duration.ofMillis(50);
    /** Tempo por tick para atualizar menus. O que não couber fica para o tick seguinte. */
    private static final long DRAWING_TIME = Duration.ofMillis(3).toNanos();

    private record Question(View view, Consumer<String> answer) {
    }

    private final Map<UUID, View> views = new HashMap<>();
    private final Map<UUID, Long> lastClicks = new HashMap<>();
    /** O chat lê em outra thread. */
    private final Map<UUID, Question> questions = new ConcurrentHashMap<>();
    private final Context context;
    private final CommandSupport commands;
    private final Supplier<MenuSettings> settings;
    private final ItemRenderer renderer;

    private @Nullable BukkitTask refresh;
    private long tick;

    public MenuService(Context context, CommandSupport commands, Supplier<MenuSettings> settings) {
        this.context = context;
        this.commands = commands;
        this.settings = settings;
        this.renderer = new ItemRenderer(context.server());
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(ClaimsModule.ID), this::start, this::stop);
    }

    private void start() {
        context.listen(this);
        refresh = context.tasks().repeat(NEXT_TICK, this::refresh);
    }

    private void stop() {
        if (refresh != null) {
            refresh.cancel();
            refresh = null;
        }
        List.copyOf(views.values()).forEach(view -> view.player.closeInventory());
        HandlerList.unregisterAll(this);
        views.clear();
        lastClicks.clear();
        questions.clear();
    }

    /** Desenha de novo os menus que já esperaram o bastante, a começar pelo mais atrasado. */
    private void refresh() {
        tick++;
        long due = tick - settings.get().refresh().toMillis() / NEXT_TICK.toMillis();
        long start = System.nanoTime();
        for (View view : views.values().stream().filter(view -> view.drawnAt <= due)
                .sorted(Comparator.comparingLong(view -> view.drawnAt)).toList()) {
            draw(view);
            if (System.nanoTime() - start > DRAWING_TIME) {
                break;
            }
        }
    }

    CommandSupport commands() {
        return commands;
    }

    void open(Player player, Screen screen) {
        open(player, screen, null, 1);
    }

    void open(Player player, Screen screen, @Nullable View previous, int page) {
        MenuSettings.Layout layout = settings.get().menus().get(screen.id());
        View view = new View(player, screen, previous, layout.size(), title(screen));
        view.page = page;
        if (fill(view)) {
            questions.remove(player.getUniqueId());
            // Abrir um inventário fecha o anterior, e o fechamento tira o menu antigo do mapa.
            player.openInventory(view.getInventory());
            views.put(player.getUniqueId(), view);
        } else {
            back(view);
        }
    }

    private Component title(Screen screen) {
        String text = settings.get().menus().get(screen.id()).title();
        return MiniMessage.miniMessage().deserialize(text, screen.title().get());
    }

    void back(View view) {
        if (view.previous == null) {
            view.player.closeInventory();
        } else {
            reopen(view.previous);
        }
    }

    private void reopen(View view) {
        open(view.player, view.screen, view.previous, view.page);
    }

    void draw(View view) {
        if (!isOpen(view)) {
            return;
        }
        if (!fill(view)) {
            back(view);
        } else if (!view.title.equals(title(view.screen))) {
            // O título de um inventário aberto não muda, como quando o terreno troca de nome.
            reopen(view);
        }
    }

    /** @return falso se o que o menu mostra não existe mais */
    private boolean fill(View view) {
        Canvas canvas = new Canvas(view, settings.get(), renderer);
        view.screen.drawing().accept(canvas);
        if (canvas.isGone()) {
            return false;
        }
        canvas.show();
        view.drawnAt = tick;
        return true;
    }

    private boolean isOpen(View view) {
        return views.get(view.player.getUniqueId()) == view;
    }

    /** O que um comando muda só aparece depois que o banco responde. */
    void drawSoon(View view) {
        context.tasks().later(AFTER_COMMAND, () -> {
            View current = views.get(view.player.getUniqueId());
            if (current != null) {
                draw(current);
            }
        });
    }

    /** Se o jogador fechou o menu enquanto isso, nada abre. */
    <T> void whenLoaded(View view, CompletableFuture<T> data, Consumer<T> next) {
        context.logFailure(data.thenAccept(loaded -> {
            if (views.containsKey(view.player.getUniqueId())) {
                next.accept(loaded);
            }
        }), "Falha ao ler os dados de um menu.");
    }

    // Texto pelo chat

    void ask(View view, String question, Consumer<String> answer, TagResolver... placeholders) {
        UUID id = view.player.getUniqueId();
        Question asked = new Question(view, answer);
        view.player.closeInventory();
        questions.put(id, asked);
        MenuSettings texts = settings.get();
        view.player.sendMessage(MiniMessage.miniMessage().deserialize(texts.texts().get(question), placeholders));
        view.player.sendMessage(MiniMessage.miniMessage().deserialize(texts.texts().get("como-responder")));
        context.tasks().later(ANSWER_TIME, () -> questions.remove(id, asked));
    }

    /** A resposta é só para o menu: ninguém mais a vê. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        Question question = questions.remove(event.getPlayer().getUniqueId());
        if (question == null) {
            return;
        }
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).strip();
        context.tasks().main().execute(() -> {
            View view = question.view();
            if (!view.player.isOnline()) {
                return;
            }
            reopen(view);
            if (!text.isEmpty() && !text.equalsIgnoreCase("cancelar") && !text.equalsIgnoreCase("cancel")) {
                question.answer().accept(text);
                drawSoon(view);
            }
        });
    }

    // Proteção

    @EventHandler(priority = EventPriority.LOWEST)
    void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof View view)) {
            return;
        }
        event.setCancelled(true);
        Consumer<Click> action = view.actions.get(event.getRawSlot());
        if (action == null || !(event.getWhoClicked() instanceof Player player) || !isOpen(view)) {
            return;
        }
        long now = System.nanoTime();
        Long last = lastClicks.put(player.getUniqueId(), now);
        if (last == null || now - last >= CLICK_INTERVAL) {
            Click click = new Click(this, view, event.getClick());
            // O jogo não deixa trocar de inventário durante o clique.
            context.tasks().main().execute(() -> {
                if (isOpen(view)) {
                    if (event.getClick() == ClickType.LEFT && BedrockPlayers.isBedrock(player.getUniqueId())) {
                        touch(click, view, action, event.getRawSlot());
                    } else {
                        action.accept(click);
                    }
                }
            });
        }
    }

    /** No celular e no console só há um tipo de clique. Um item com mais de um pergunta o que fazer. */
    private void touch(Click click, View view, Consumer<Click> action, int slot) {
        ItemStack item = view.getInventory().getItem(slot);
        List<Touch> touches = item == null ? List.of() : Touch.of(item, settings.get().texts());
        if (touches.size() < 2) {
            action.accept(click);
            return;
        }
        click.open(new Screen("acoes", canvas -> canvas.list(touches, touch -> new Entry("acao", Look.PLAIN, chosen -> {
            chosen.back();
            action.accept(new Click(this, view, touch.type()));
        }, unparsed("acao", touch.text())))));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof View) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder(false) instanceof View view) {
            views.remove(view.player.getUniqueId(), view);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        views.remove(id);
        lastClicks.remove(id);
        questions.remove(id);
    }
}
