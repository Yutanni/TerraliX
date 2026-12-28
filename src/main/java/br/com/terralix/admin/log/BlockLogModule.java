package br.com.terralix.admin.log;

import br.com.terralix.admin.rollback.RollbackService;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.event.HandlerList;
import org.bukkit.scheduler.BukkitTask;

/** Liga o registro de blocos e grava os lotes. */
public final class BlockLogModule implements Module {

    private static final Duration FLUSH_INTERVAL = Duration.ofSeconds(2);
    private static final Duration PURGE_INTERVAL = Duration.ofHours(6);

    private final List<BukkitTask> running = new ArrayList<>();
    private final Context context;
    private final BlockLog log;
    private final RollbackService rollbacks;
    private final BlockLogListener listener;

    public BlockLogModule(Context context, BlockLog log, RollbackService rollbacks) {
        this.context = context;
        this.log = log;
        this.rollbacks = rollbacks;
        this.listener = new BlockLogListener(context, log);
    }

    @Override
    public String id() {
        return BlockLog.MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        context.listen(listener);
        log.purge();
        running.add(context.tasks().repeat(FLUSH_INTERVAL, log::flush));
        running.add(context.tasks().repeat(PURGE_INTERVAL, log::purge));
    }

    @Override
    public void disable() {
        HandlerList.unregisterAll(listener);
        running.forEach(BukkitTask::cancel);
        running.clear();
        rollbacks.stop();
        log.flush();
    }
}
