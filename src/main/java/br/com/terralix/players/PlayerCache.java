package br.com.terralix.players;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

/**
 * Guarda um dado de cada jogador enquanto ele está no servidor. A leitura começa quando ele entra
 * e termina logo depois, sem o servidor esperar o banco. Tudo roda na thread principal.
 */
public final class PlayerCache<T> implements Listener {

    private final Map<UUID, T> loaded = new HashMap<>();
    /** Leituras em andamento. Quem sai e volta troca a marca, e a leitura antiga é descartada. */
    private final Map<UUID, Object> loading = new HashMap<>();
    private final Plugin plugin;
    private final Function<UUID, CompletableFuture<T>> loader;
    private final Executor mainThread;

    public PlayerCache(Plugin plugin, Function<UUID, CompletableFuture<T>> loader, Executor mainThread) {
        this.plugin = plugin;
        this.loader = loader;
        this.mainThread = mainThread;
    }

    /** Lê também quem já está no servidor, por causa do reload. */
    public void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getOnlinePlayers().forEach(player -> load(player.getUniqueId()));
    }

    public void stop() {
        HandlerList.unregisterAll(this);
        loaded.clear();
        loading.clear();
    }

    /** Vazio se o jogador não está no servidor ou se os dados dele ainda não chegaram. */
    public Optional<T> get(UUID player) {
        return Optional.ofNullable(loaded.get(player));
    }

    /** Troca o dado de um jogador, se ele estiver no servidor. */
    public void update(UUID player, UnaryOperator<T> change) {
        loaded.computeIfPresent(player, (id, value) -> change.apply(value));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        loaded.remove(event.getPlayer().getUniqueId());
        loading.remove(event.getPlayer().getUniqueId());
    }

    private void load(UUID player) {
        Object mark = new Object();
        loading.put(player, mark);
        loader.apply(player).whenCompleteAsync((value, error) -> {
            if (loading.get(player) != mark) {
                return;
            }
            loading.remove(player);
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Falha ao ler os dados de " + player + ".", error);
            } else {
                loaded.put(player, value);
            }
        }, mainThread);
    }
}
