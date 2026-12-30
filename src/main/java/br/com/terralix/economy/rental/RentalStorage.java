package br.com.terralix.economy.rental;

import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Handover;
import br.com.terralix.platform.Platform;
import br.com.terralix.storage.Sql;
import br.com.terralix.utils.Items;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.logging.Level;
import java.util.stream.Collectors;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * O guarda-volumes: o que sobrou nos baús no fim da retirada espera aqui, sem prazo, por quem
 * alugava o lugar. Usado na thread principal.
 */
public final class RentalStorage {

    /** Quantas pilhas saem do banco de uma vez. Um inventário cheio tem 36. */
    private static final int BATCH = 36;

    private record Stored(long id, byte[] item) {
    }

    /** O que saiu de uma reserva, já decidido o destino de cada linha. */
    private static final class Outcome {

        private final List<Long> gone = new ArrayList<>();
        private final List<Long> waiting = new ArrayList<>();
        private final List<Long> doubtful = new ArrayList<>();
        /** O que sobrou das pilhas que couberam só em parte. */
        private final Map<Long, byte[]> partial = new HashMap<>();
        private final List<String> given = new ArrayList<>();
    }

    /** Quantas pilhas cada jogador tem guardadas. */
    private final Map<UUID, Integer> counts = new HashMap<>();
    /** As que esperam a administração, porque uma entrega foi interrompida. */
    private final Map<UUID, Integer> reviewing = new HashMap<>();
    private final Set<UUID> delivering = new HashSet<>();
    private final Context context;
    private final ContainerAccess containers;
    private final Handover handover;

    RentalStorage(Context context, ContainerAccess containers) {
        this.context = context;
        this.containers = containers;
        this.handover = new Handover(context, Handover.ITEMS);
    }

    /** Antes da primeira entrega, quando o servidor liga. */
    public void recover() {
        context.logFailure(handover.recover().thenAccept(players -> players.stream()
                .collect(Collectors.groupingBy(player -> player, Collectors.counting())).forEach((player, stacks) ->
                        context.logger().severe("O servidor parou enquanto " + context.names().of(player) + " pegava " + stacks
                                + " pilhas de itens do guarda-volumes. Confira o inventário e responda com "
                                + "/terreno admin entregas " + context.names().of(player) + "."))),
                "Falha ao conferir as entregas interrompidas do guarda-volumes.");
    }

    public void stop() {
        handover.stop();
    }

    void activate() {
        count("WAITING", counts);
        count("REVIEW", reviewing);
    }

    private void count(String state, Map<UUID, Integer> into) {
        into.clear();
        context.database().query(connection -> Sql.list(connection,
                "SELECT player_uuid, COUNT(*) FROM rental_storage WHERE state = ? GROUP BY player_uuid",
                row -> Map.entry(UUID.fromString(row.getString(1)), row.getInt(2)), state)).join()
                .forEach(entry -> into.put(entry.getKey(), entry.getValue()));
    }

    void deactivate() {
        counts.clear();
        reviewing.clear();
        delivering.clear();
    }

    public int count(UUID player) {
        return counts.getOrDefault(player, 0);
    }

    /** Quantas pilhas do jogador a administração precisa conferir antes de ele poder pegar. */
    public int inReview(UUID player) {
        return reviewing.getOrDefault(player, 0);
    }

    /** A administração respondeu sobre pilhas em conferência: as que não chegaram voltam ao guarda-volumes. */
    public void answered(UUID player, int stacks, boolean arrived) {
        change(reviewing, player, -stacks);
        if (!arrived) {
            change(counts, player, stacks);
        }
    }

    private static void change(Map<UUID, Integer> counts, UUID player, int difference) {
        counts.compute(player, (key, count) -> {
            int now = (count == null ? 0 : count) + difference;
            return now > 0 ? now : null;
        });
    }

    /** Onde está o primeiro baú com itens, se houver. */
    CompletableFuture<Optional<Location>> firstFilled(World world, Subdivision.Box box) {
        return search(world, box, chunks(box), 0);
    }

    private CompletableFuture<Optional<Location>> search(World world, Subdivision.Box box, List<int[]> chunks, int next) {
        if (next == chunks.size()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        int[] chunk = chunks.get(next);
        return containers.containers(world, box, chunk[0], chunk[1]).thenCompose(found -> {
            Optional<Location> filled = found.stream().filter(container -> !Items.isEmpty(container.inventory()))
                    .map(ContainerAccess.Container::at).findFirst();
            return filled.isPresent() ? CompletableFuture.completedFuture(filled) : search(world, box, chunks, next + 1);
        });
    }

    /**
     * Leva para o guarda-volumes tudo o que está nos baús, um chunk por vez. Quem chama já tirou o
     * acesso de todos.
     *
     * @return quantas pilhas foram guardadas
     */
    public CompletableFuture<Integer> collect(World world, Subdivision.Box box, UUID player, String place) {
        return collect(world, box, player, place, chunks(box), 0, 0);
    }

    private CompletableFuture<Integer> collect(World world, Subdivision.Box box, UUID player, String place,
                                               List<int[]> chunks, int next, int total) {
        if (next == chunks.size()) {
            return CompletableFuture.completedFuture(total);
        }
        int[] chunk = chunks.get(next);
        return containers.containers(world, box, chunk[0], chunk[1])
                .thenCompose(found -> store(found, player, place))
                .thenCompose(stored -> collect(world, box, player, place, chunks, next + 1, total + stored));
    }

    private CompletableFuture<Integer> store(List<ContainerAccess.Container> found, UUID player, String place) {
        Map<Inventory, ItemStack[]> taken = new LinkedHashMap<>();
        List<byte[]> items = new ArrayList<>();
        for (ContainerAccess.Container container : found) {
            Inventory inventory = container.inventory();
            List.copyOf(inventory.getViewers()).forEach(HumanEntity::closeInventory);
            ItemStack[] contents = Arrays.stream(inventory.getContents())
                    .map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
            if (Items.isEmpty(inventory)) {
                continue;
            }
            Arrays.stream(contents).filter(item -> item != null && !Items.isEmpty(item))
                    .map(Platform.current()::save).forEach(items::add);
            taken.put(inventory, contents);
        }
        if (items.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        // Os itens saem dos baús antes de entrar no banco, para nunca estarem nos dois lugares.
        taken.keySet().forEach(Inventory::clear);
        return context.write(connection -> {
            for (byte[] item : items) {
                Sql.update(connection, "INSERT INTO rental_storage (player_uuid, place, item, created_at) "
                        + "VALUES (?, ?, ?, ?)", player, place, item, System.currentTimeMillis());
            }
            return items.size();
        }).whenComplete((stored, error) -> {
            if (error == null) {
                change(counts, player, stored);
            } else {
                taken.forEach(Inventory::setContents);
            }
        });
    }

    /**
     * Entrega o que couber no inventário. O que não couber continua guardado.
     *
     * @return quantas pilhas ainda ficaram
     */
    public CompletableFuture<Integer> deliver(Player player) {
        UUID id = player.getUniqueId();
        if (!delivering.add(id)) {
            return CompletableFuture.completedFuture(count(id));
        }
        return handover.reserve(id, BATCH, "id, item", row -> new Stored(row.getLong(1), row.getBytes(2)))
                .thenCompose(reserved -> {
                    // Quem saiu e voltou enquanto isso é outro objeto Player.
                    Outcome outcome = give(context.server().getPlayer(id), reserved);
                    int gone = outcome.gone.size() + outcome.doubtful.size();
                    return handover.finish(outcome.gone, outcome.waiting, outcome.doubtful, connection -> save(connection, id, outcome))
                            .whenComplete((ignored, error) -> {
                                // Sem o resultado no banco, nada do que foi reservado pode ser entregue de novo.
                                change(counts, id, error == null ? -gone : -reserved.size());
                                change(reviewing, id, error == null ? outcome.doubtful.size() : reserved.size());
                            });
                }).handle((ignored, error) -> {
                    delivering.remove(id);
                    if (error != null) {
                        throw new CompletionException(error);
                    }
                    return count(id);
                });
    }

    private Outcome give(@Nullable Player player, List<Stored> reserved) {
        Outcome outcome = new Outcome();
        if (player == null) {
            reserved.forEach(entry -> outcome.waiting.add(entry.id()));
            return outcome;
        }
        // Tudo é lido antes de a primeira pilha ser entregue: uma ilegível não pode interromper as outras.
        Map<Long, ItemStack> items = new TreeMap<>();
        for (Stored entry : reserved) {
            try {
                items.put(entry.id(), Platform.current().read(entry.item()));
            } catch (RuntimeException e) {
                outcome.doubtful.add(entry.id());
                context.logger().log(Level.SEVERE, "A pilha " + entry.id() + " do guarda-volumes de " + player.getName()
                        + " não pôde ser lida. Ela continua guardada.", e);
            }
        }
        items.forEach((entry, item) -> {
            handover.start(entry);
            String name = item.getType().name().toLowerCase(Locale.ROOT);
            int before = item.getAmount();
            int left;
            try {
                left = player.getInventory().addItem(item).values().stream().mapToInt(ItemStack::getAmount).sum();
            } catch (RuntimeException e) {
                outcome.doubtful.add(entry);
                context.logger().log(Level.SEVERE, "Falha ao entregar uma pilha do guarda-volumes, que continua lá: "
                        + entry + ", " + player.getName() + ".", e);
                return;
            }
            if (left == 0) {
                outcome.gone.add(entry);
            } else {
                outcome.waiting.add(entry);
                if (left < before) {
                    outcome.partial.put(entry, Platform.current().save(Items.withAmount(item, left)));
                }
            }
            if (left < before) {
                outcome.given.add(name + " x" + (before - left));
            }
        });
        return outcome;
    }

    /** O histórico serve para a administração repor o que se perder se o servidor cair antes de salvar o inventário. */
    private static void save(Connection connection, UUID player, Outcome outcome) throws SQLException {
        for (Map.Entry<Long, byte[]> entry : outcome.partial.entrySet()) {
            Sql.update(connection, "UPDATE rental_storage SET item = ? WHERE id = ?", entry.getValue(), entry.getKey());
        }
        if (!outcome.given.isEmpty()) {
            AuditLog.insert(connection, new AuditLog.Entry(null, player, "STORAGE_COLLECTED", null,
                    String.join(", ", outcome.given)));
        }
    }

    private static List<int[]> chunks(Subdivision.Box box) {
        List<int[]> chunks = new ArrayList<>();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                chunks.add(new int[] {x, z});
            }
        }
        return chunks;
    }
}
