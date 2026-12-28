package br.com.terralix.core;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.Messages;
import br.com.terralix.config.Settings;
import br.com.terralix.economy.EconomyGateway;
import br.com.terralix.permissions.ClaimAccess;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.SqlWork;
import br.com.terralix.utils.PlayerNames;
import br.com.terralix.utils.Tasks;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * As peças que quase toda parte do plugin usa: servidor, banco, terrenos, jogadores e textos.
 *
 * @param activeModules diz se um módulo está ligado
 */
public record Context(Plugin plugin, Tasks tasks, Database database, ClaimService claims, ClaimAccess access,
                      PlayerNames names, PlayerSettings players, EconomyGateway economy, Activities activities,
                      AuditLog audit, Supplier<Settings> settings, Supplier<Messages> messages,
                      Predicate<String> activeModules) {

    public Logger logger() {
        return plugin.getLogger();
    }

    public Server server() {
        return plugin.getServer();
    }

    public boolean isActive(String module) {
        return activeModules.test(module);
    }

    /** Lê do banco e continua na thread principal. */
    public <T> CompletableFuture<T> read(SqlWork<T> work) {
        return database.query(work).thenApplyAsync(Function.identity(), tasks.main());
    }

    /** Grava no banco, por inteiro ou nada, e continua na thread principal. */
    public <T> CompletableFuture<T> write(SqlWork<T> work) {
        return database.transaction(work).thenApplyAsync(Function.identity(), tasks.main());
    }

    /** Para trabalhos que ninguém está esperando: uma falha vai para o console. */
    public void logFailure(CompletableFuture<?> work, String what) {
        work.whenComplete((ignored, error) -> {
            if (error != null) {
                logger().log(Level.SEVERE, what, error);
            }
        });
    }

    public void listen(Listener listener) {
        server().getPluginManager().registerEvents(listener, plugin);
    }

    /** Um módulo cujo trabalho todo é ouvir eventos. */
    public SimpleModule listening(String id, Set<String> dependencies, Listener listener) {
        return new SimpleModule(id, dependencies, () -> listen(listener), () -> HandlerList.unregisterAll(listener));
    }
}
