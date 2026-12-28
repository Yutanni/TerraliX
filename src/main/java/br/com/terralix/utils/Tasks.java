package br.com.terralix.utils;

import java.time.Duration;
import java.util.concurrent.Executor;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Agendamento na thread principal do servidor. */
public final class Tasks {

    private static final long MILLIS_PER_TICK = 50;

    private final Plugin plugin;

    public Tasks(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Executor da thread principal, para continuar depois do banco:
     * {@code database.query(...).thenAcceptAsync(resultado -> ..., tasks.main())}.
     *
     * <p>Com o plugin desligado o trabalho é descartado: não há mais o que atualizar no jogo.
     */
    public Executor main() {
        return work -> {
            if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, work);
            }
        };
    }

    /** Executa {@code work} uma vez, depois de {@code delay}. */
    public BukkitTask later(Duration delay, Runnable work) {
        return plugin.getServer().getScheduler().runTaskLater(plugin, work, ticks(delay));
    }

    /** Repete {@code work}; a primeira execução acontece depois de um intervalo completo. */
    public BukkitTask repeat(Duration interval, Runnable work) {
        return plugin.getServer().getScheduler().runTaskTimer(plugin, work, ticks(interval), ticks(interval));
    }

    private static long ticks(Duration duration) {
        return Math.max(1, duration.toMillis() / MILLIS_PER_TICK);
    }
}
