package br.com.terralix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/**
 * Um servidor com muito mais terrenos do que o normal. Os limites são folgados, para um computador
 * lento não reprovar o teste: eles pegam o que cresce com o número de terrenos e não deveria.
 */
class LoadTest extends PluginTest {

    private static final int CLAIMS = 10_000;
    private static final int PER_ROW = 100;
    private static final int OWNERS = 2_500;
    private static final int LOGS = 200_000;
    /** Distância entre os cantos de dois vizinhos. */
    private static final int STEP = 40;

    /** Um tick tem 50 ms para tudo o que acontece no servidor. */
    private static final double TICK = 50;

    private PlayerMock ana;

    private static UUID owner(int number) {
        return new UUID(7, number);
    }

    @BeforeEach
    void fill() throws Exception {
        ana = player("ana");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataPath().resolve("terralix.db"))) {
            c.setAutoCommit(false);
            insert(c, "INSERT INTO claims (id, owner_uuid, world_uuid, min_x, min_z, max_x, max_z, name, access, created_at, "
                    + "last_activity_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PUBLIC', ?, ?)", CLAIMS, (s, i) -> {
                int x = i % PER_ROW * STEP + 100;
                int z = i / PER_ROW * STEP + 100;
                set(s, i + 1, i == 0 ? ana.getUniqueId() : owner(i % OWNERS), world.getUID(), x, z, x + 29, z + 29,
                        "Terreno " + i, System.currentTimeMillis(), System.currentTimeMillis());
            });
            insert(c, "INSERT INTO claim_members (claim_id, player_uuid, role, added_by, added_at) VALUES (?, ?, 'BUILDER', ?, 0)",
                    CLAIMS * 5, (s, i) -> set(s, i / 5 + 1, owner(OWNERS + i), owner(0)));
            insert(c, "INSERT INTO claim_visits (claim_id, visitor_uuid, entered_at, left_at) VALUES (?, ?, 0, 60000)",
                    CLAIMS * 10, (s, i) -> set(s, i / 10 + 1, owner(i % OWNERS)));
            insert(c, "INSERT INTO claim_logs (claim_id, actor_uuid, action, world_uuid, x, y, z, created_at) "
                    + "VALUES (?, ?, 'BLOCK_BREAK', ?, ?, 64, ?, ?)", LOGS, (s, i) -> set(s, i % CLAIMS + 1, owner(i % OWNERS),
                    world.getUID(), i % PER_ROW * STEP + 100, 100, System.currentTimeMillis()));
            c.commit();
        }
        long start = System.nanoTime();
        plugin.reload();
        double loading = since(start);
        System.out.printf("carregar: %.0f ms%n", loading);
        settle();
        assertTrue(loading < TimeUnit.SECONDS.toMillis(20), "carregar levou " + loading + " ms");
    }

    private interface Row {
        void fill(PreparedStatement statement, int number) throws SQLException;
    }

    private static void insert(Connection connection, String sql, int rows, Row row) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < rows; i++) {
                row.fill(statement, i);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void set(PreparedStatement statement, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            statement.setObject(i + 1, values[i] instanceof UUID id ? id.toString() : values[i]);
        }
    }

    private static double since(long start) {
        return (System.nanoTime() - start) / 1e6;
    }

    private interface Work {
        void run(int number) throws Exception;
    }

    /** Tempo médio na thread principal, sem contar as primeiras vezes, em que o Java ainda está compilando. */
    private static double time(String what, int times, Work work) throws Exception {
        for (int i = 0; i < times; i++) {
            work.run(i);
        }
        long start = System.nanoTime();
        for (int i = 0; i < times; i++) {
            work.run(i);
        }
        double average = since(start) / times;
        System.out.printf("%s: %.4f ms%n", what, average);
        return average;
    }

    @Test
    void dezMilTerrenosNaoPesamNoTick() throws Exception {
        assertEquals(CLAIMS, Integer.parseInt(query("SELECT COUNT(*) FROM claims").getFirst()));
        // Cem jogadores andando e quebrando blocos ao mesmo tempo.
        double move = time("andar", 2_000, i -> {
            Location from = new Location(world, 90 + i % 3_000, 5, 105);
            server.getPluginManager().callEvent(new PlayerMoveEvent(ana, from, from.clone().add(1, 0, 0)));
        });
        double dig = time("quebrar", 2_000, i -> server.getPluginManager().callEvent(
                new BlockBreakEvent(world.getBlockAt(100 + i % 25, 4, 105), ana)));
        assertTrue((move + dig) * 100 < TICK, "andar " + move + " ms, quebrar " + dig + " ms");

        for (String command : new String[] {"terreno", "terreno listar", "terreno info", "terreno visitar", "terreno explorar", "terreno subs"}) {
            double took = time(command, 40, i -> say(ana, command));
            assertTrue(took < TICK, command + " levou " + took + " ms");
        }
        for (String command : new String[] {"terreno admin historico", "terreno admin estatisticas", "terreno admin sobreposicoes",
                "terreno admin listar"}) {
            ana.setOp(true);
            time(command, 20, i -> say(ana, command));
        }
    }

    /** Um menu aberto se desenha de novo a cada segundo, para cada jogador. */
    @Test
    void menusAbertosNaoPesamNoTick() throws Exception {
        ana.setOp(true);
        double idle = time("segundo sem menu", 20, i -> server.getScheduler().performTicks(20));
        ana.performCommand("terreno");
        double main = time("menu principal", 20, i -> server.getScheduler().performTicks(20)) - idle;
        press(30);
        double central = time("menu de visitas", 20, i -> server.getScheduler().performTicks(20)) - idle;
        ana.performCommand("terreno");
        press(53);
        press(10);
        double all = time("menu com todos os terrenos", 20, i -> server.getScheduler().performTicks(20)) - idle;
        assertTrue(main < TICK / 5 && central < TICK && all < TICK, main + ", " + central + ", " + all);
    }

    private void press(int slot) throws InterruptedException {
        Thread.sleep(125);
        String before = title();
        server.getPluginManager().callEvent(new InventoryClickEvent(ana.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                slot, ClickType.LEFT, InventoryAction.PICKUP_ALL));
        settle();
        assertNotEquals(before, title());
    }

    private String title() {
        return PlainTextComponentSerializer.plainText().serialize(ana.getOpenInventory().title());
    }
}
