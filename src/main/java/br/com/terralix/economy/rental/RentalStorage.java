package br.com.terralix.economy.rental;

import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.core.Context;
import br.com.terralix.storage.Sql;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * O guarda-volumes: o que sobrou nos baús no fim da retirada espera aqui, sem prazo, por quem
 * alugava o lugar. Usado na thread principal.
 */
public final class RentalStorage {

    /** Quantas pilhas saem do banco de uma vez. Um inventário cheio tem 36. */
    private static final int BATCH = 36;

    private record Stored(long id, byte[] item) {
    }

    /** Quantas pilhas cada jogador tem guardadas. */
    private final Map<UUID, Integer> counts = new HashMap<>();
    private final Set<UUID> delivering = new HashSet<>();
    private final Context context;
    private final ContainerAccess containers;

    RentalStorage(Context context, ContainerAccess containers) {
        this.context = context;
        this.containers = containers;
    }

    void activate() {
        counts.clear();
        context.database().query(connection -> Sql.list(connection,
                "SELECT player_uuid, COUNT(*) FROM rental_storage GROUP BY player_uuid",
                row -> Map.entry(UUID.fromString(row.getString(1)), row.getInt(2)))).join()
                .forEach(entry -> counts.put(entry.getKey(), entry.getValue()));
    }

    void deactivate() {
        counts.clear();
        delivering.clear();
    }

    public int count(UUID player) {
        return counts.getOrDefault(player, 0);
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
            Optional<Location> filled = found.stream().filter(container -> !container.inventory().isEmpty())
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
            if (inventory.isEmpty()) {
                continue;
            }
            Arrays.stream(contents).filter(item -> item != null && !item.isEmpty())
                    .map(ItemStack::serializeAsBytes).forEach(items::add);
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
                counts.merge(player, stored, Integer::sum);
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
        return context.read(connection -> Sql.list(connection,
                "SELECT id, item FROM rental_storage WHERE player_uuid = ? ORDER BY id LIMIT ?",
                row -> new Stored(row.getLong(1), row.getBytes(2)), id, BATCH)).thenCompose(stored -> {
            if (!player.isOnline()) {
                return CompletableFuture.completedFuture(0);
            }
            Map<Long, byte[]> partial = new HashMap<>();
            List<Long> gone = new ArrayList<>();
            for (Stored entry : stored) {
                ItemStack item = ItemStack.deserializeBytes(entry.item());
                int before = item.getAmount();
                int left = player.getInventory().addItem(item).values().stream().mapToInt(ItemStack::getAmount).sum();
                if (left == 0) {
                    gone.add(entry.id());
                } else if (left < before) {
                    partial.put(entry.id(), item.asQuantity(left).serializeAsBytes());
                }
            }
            return remove(gone, partial);
        }).handle((removed, error) -> {
            delivering.remove(id);
            if (error != null) {
                throw new CompletionException(error);
            }
            counts.computeIfPresent(id, (key, count) -> count > removed ? count - removed : null);
            return count(id);
        });
    }

    private CompletableFuture<Integer> remove(List<Long> gone, Map<Long, byte[]> partial) {
        return context.write(connection -> {
            for (long id : gone) {
                Sql.update(connection, "DELETE FROM rental_storage WHERE id = ?", id);
            }
            for (Map.Entry<Long, byte[]> entry : partial.entrySet()) {
                Sql.update(connection, "UPDATE rental_storage SET item = ? WHERE id = ?", entry.getValue(), entry.getKey());
            }
            return gone.size();
        });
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
