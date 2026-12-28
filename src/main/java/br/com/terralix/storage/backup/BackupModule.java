package br.com.terralix.storage.backup;

import br.com.terralix.config.Settings;
import br.com.terralix.core.Module;
import br.com.terralix.utils.Tasks;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.scheduler.BukkitTask;

/** Faz backups automáticos em intervalos regulares. */
public final class BackupModule implements Module {

    private final BackupService backups;
    private final Supplier<Settings> settings;
    private final Tasks tasks;
    private final Logger logger;

    private BukkitTask task;

    public BackupModule(BackupService backups, Supplier<Settings> settings, Tasks tasks, Logger logger) {
        this.backups = backups;
        this.settings = settings;
        this.tasks = tasks;
        this.logger = logger;
    }

    @Override
    public String id() {
        return "backup";
    }

    @Override
    public void enable() {
        Settings.Backup config = settings.get().backup();
        task = tasks.repeat(config.interval(), () -> run(config.keep()));
    }

    @Override
    public void disable() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void run(int keep) {
        backups.create(keep).whenComplete((file, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "O backup automático falhou.", error);
            } else {
                logger.info("Backup automático criado: " + file.getFileName());
            }
        });
    }
}
