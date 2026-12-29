package br.com.terralix.admin.rollback;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.admin.log.LogEntry;
import br.com.terralix.core.Context;
import br.com.terralix.integration.BlockHistory;
import br.com.terralix.teleport.WorldAccess;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Desfaz mudanças de blocos registradas nos terrenos. O administrador vê uma prévia que só aparece
 * para ele, confirma e, se mudar de ideia, pode refazer o que o último rollback desfez.
 *
 * <p>Só os blocos voltam. O conteúdo de baús não é registrado, então um baú com itens nunca é tocado.
 */
public final class RollbackService {

    private static final Duration PREVIEW = Duration.ofMinutes(2);
    private static final Duration NEXT_TICK = Duration.ofMillis(50);

    /**
     * Um bloco a mudar.
     *
     * @param expected o que deveria estar lá; se for outra coisa, alguém mexeu depois e o bloco fica como está
     * @param entries  registros que a mudança desfaz ou refaz
     */
    private record Step(AuditLog.Position at, BlockData expected, BlockData target, List<Long> entries) {
    }

    /** @param undo se refaz o que um rollback tinha desfeito */
    private record Plan(List<Step> steps, boolean undo) {
    }

    /** O resultado, para avisar quem pediu. */
    public record Result(int changed, int skipped, boolean undo) {
    }

    /** Um trabalho em andamento. */
    private static final class Job {

        private final UUID admin;
        private final Plan plan;
        private final Iterator<Step> remaining;
        private final Consumer<Result> finished;
        private final List<Step> done = new ArrayList<>();
        private @Nullable Long readyChunk;
        private boolean loading;

        private Job(UUID admin, Plan plan, Consumer<Result> finished) {
            this.admin = admin;
            this.plan = plan;
            this.remaining = plan.steps().iterator();
            this.finished = finished;
        }
    }

    private final Map<UUID, Plan> previews = new HashMap<>();
    /** O último rollback de cada administrador, para poder refazer. */
    private final Map<UUID, Plan> last = new HashMap<>();
    private final Context context;
    private final WorldAccess worlds;
    private final BlockHistory history;

    private @Nullable Job job;
    private @Nullable Step next;
    private @Nullable BukkitTask ticking;

    public RollbackService(Context context, WorldAccess worlds, BlockHistory history) {
        this.context = context;
        this.worlds = worlds;
        this.history = history;
    }

    /** O que já mudou é gravado antes de o servidor desligar. */
    public void stop() {
        if (job != null) {
            finish(job);
        }
        List.copyOf(previews.keySet()).forEach(this::cancel);
    }

    // Prévia

    /**
     * Mostra ao administrador como o lugar ficaria.
     *
     * @param entries do mais novo para o mais antigo
     * @return quantos blocos mudariam
     */
    public int preview(Player admin, List<LogEntry> entries) {
        cancel(admin.getUniqueId());
        Plan plan = plan(entries);
        if (plan.steps().isEmpty()) {
            return 0;
        }
        previews.put(admin.getUniqueId(), plan);
        show(admin, plan, true);
        context.tasks().later(PREVIEW, () -> {
            if (previews.get(admin.getUniqueId()) == plan) {
                cancel(admin.getUniqueId());
            }
        });
        return plan.steps().size();
    }

    private Plan plan(List<LogEntry> entries) {
        // Por chunk, para carregar cada um só uma vez.
        Map<AuditLog.Position, List<LogEntry>> places = new TreeMap<>(Comparator.comparing(AuditLog.Position::world)
                .thenComparing(at -> at.x() >> 4).thenComparing(at -> at.z() >> 4).thenComparing(AuditLog.Position::y)
                .thenComparing(AuditLog.Position::x).thenComparing(AuditLog.Position::z));
        entries.forEach(entry -> places.computeIfAbsent(entry.position(), at -> new ArrayList<>()).add(entry));
        List<Step> steps = new ArrayList<>();
        places.forEach((at, here) -> {
            Optional<BlockData> now = data(here.getFirst().after());
            Optional<BlockData> before = data(here.getLast().before());
            if (context.server().getWorld(at.world()) != null && now.isPresent() && before.isPresent()) {
                steps.add(new Step(at, now.get(), before.get(), here.stream().map(LogEntry::id).toList()));
            }
        });
        return new Plan(steps, false);
    }

    /** Vazio se o bloco não existe mais nesta versão do jogo. */
    private Optional<BlockData> data(@Nullable String text) {
        try {
            return text == null ? Optional.empty() : Optional.of(context.server().createBlockData(text));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** @param planned falso mostra de novo os blocos de verdade */
    private static void show(Player admin, Plan plan, boolean planned) {
        World world = admin.getWorld();
        List<BlockState> blocks = new ArrayList<>();
        for (Step step : plan.steps()) {
            AuditLog.Position at = step.at();
            if (at.world().equals(world.getUID()) && world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) {
                BlockState shown = world.getBlockAt(at.x(), at.y(), at.z()).getState();
                if (planned) {
                    shown.setBlockData(step.target());
                }
                blocks.add(shown);
            }
        }
        if (!blocks.isEmpty()) {
            admin.sendBlockChanges(blocks);
        }
    }

    /** @return falso se não havia prévia */
    public boolean cancel(UUID admin) {
        Plan plan = previews.remove(admin);
        Player online = context.server().getPlayer(admin);
        if (plan != null && online != null) {
            show(online, plan, false);
        }
        return plan != null;
    }

    // Execução

    /** Só um por vez, para dois rollbacks não disputarem os mesmos blocos. */
    public boolean isRunning() {
        return job != null;
    }

    /** @return falso se não há o que confirmar */
    public boolean confirm(UUID admin, Consumer<Result> finished) {
        Plan plan = previews.remove(admin);
        return plan != null && start(admin, plan, finished);
    }

    /** Refaz o que o último rollback do administrador desfez. @return falso se não há nenhum */
    public boolean undo(UUID admin, Consumer<Result> finished) {
        Plan plan = last.remove(admin);
        return plan != null && start(admin, plan, finished);
    }

    private boolean start(UUID admin, Plan plan, Consumer<Result> finished) {
        if (job != null) {
            throw new IllegalStateException("Já há um rollback em andamento");
        }
        job = new Job(admin, plan, finished);
        ticking = context.tasks().repeat(NEXT_TICK, this::advance);
        return true;
    }

    private void advance() {
        Job current = job;
        if (current == null || current.loading) {
            return;
        }
        for (int i = context.settings().get().logs().blocksPerTick(); i > 0; i--) {
            if (next == null && !current.remaining.hasNext()) {
                finish(current);
                return;
            }
            Step step = next == null ? current.remaining.next() : next;
            World world = context.server().getWorld(step.at().world());
            if (world != null && !isReady(current, world, step)) {
                next = step;
                return;
            }
            next = null;
            if (world != null) {
                apply(current, world.getBlockAt(step.at().x(), step.at().y(), step.at().z()), step);
            }
        }
    }

    /** Começa a carregar o chunk do bloco se ele ainda não estiver pronto. */
    private boolean isReady(Job current, World world, Step step) {
        AuditLog.Position at = step.at();
        long chunk = (long) (at.x() >> 4) << 32 | (at.z() >> 4) & 0xFFFFFFFFL;
        if (Objects.equals(current.readyChunk, chunk) || world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) {
            return true;
        }
        current.loading = true;
        worlds.load(new Location(world, at.x(), at.y(), at.z()), 0).whenCompleteAsync((ignored, error) -> {
            current.loading = false;
            current.readyChunk = chunk;
        }, context.tasks().main());
        return false;
    }

    private void apply(Job current, Block block, Step step) {
        BlockData now = block.getBlockData();
        if (!isAsExpected(now, step.expected()) || hasItems(block)) {
            return;
        }
        // Sem atualizar os vizinhos: areia não cai e a água não corre no meio do trabalho.
        block.setBlockData(step.target(), false);
        history.changed(current.admin, block.getLocation(), now, step.target());
        current.done.add(new Step(step.at(), step.target(), now, step.entries()));
    }

    /** Uma porta aberta continua sendo a mesma porta, e a água pode ter entrado onde havia ar. */
    private static boolean isAsExpected(BlockData now, BlockData expected) {
        Material material = now.getMaterial();
        return expected.getMaterial().isAir() ? material.isAir() || material == Material.WATER || material == Material.LAVA
                : material == expected.getMaterial();
    }

    private static boolean hasItems(Block block) {
        return block.getState() instanceof BlockInventoryHolder holder && !holder.getInventory().isEmpty();
    }

    private void finish(Job current) {
        job = null;
        next = null;
        if (ticking != null) {
            ticking.cancel();
            ticking = null;
        }
        boolean undo = current.plan.undo();
        Result result = new Result(current.done.size(), current.plan.steps().size() - current.done.size(), undo);
        if (!undo && !current.done.isEmpty()) {
            last.put(current.admin, new Plan(List.copyOf(current.done), true));
        }
        context.logFailure(context.write(connection -> {
            try (PreparedStatement statement =
                         connection.prepareStatement("UPDATE claim_logs SET rolled_back = ? WHERE id = ?")) {
                for (Step step : current.done) {
                    for (long entry : step.entries()) {
                        statement.setInt(1, undo ? 0 : 1);
                        statement.setLong(2, entry);
                        statement.addBatch();
                    }
                }
                statement.executeBatch();
            }
            AuditLog.insert(connection, new AuditLog.Entry(null, current.admin, undo ? "ROLLBACK_UNDONE" : "ROLLBACK",
                    null, "blocos=" + result.changed() + "; pulados=" + result.skipped()));
            return (Void) null;
        }), "Falha ao marcar os registros de um rollback.");
        current.finished.accept(result);
    }
}
