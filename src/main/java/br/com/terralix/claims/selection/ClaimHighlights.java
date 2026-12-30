package br.com.terralix.claims.selection;

import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimColor;
import br.com.terralix.config.Settings;
import br.com.terralix.platform.BlockLook;
import br.com.terralix.platform.Platform;
import br.com.terralix.players.BedrockPlayers;
import br.com.terralix.utils.Api;
import br.com.terralix.utils.Materials;
import br.com.terralix.utils.Tasks;
import br.com.terralix.utils.Worlds;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Mostra os limites de áreas com blocos brilhantes sobre o chão, que só um jogador vê.
 *
 * <p>São entidades de exibição: não mudam o mundo, não atrapalham cliques e não são salvas. Elas existem da 1.20.2 em
 * diante. Antes disso, e para quem joga pelo celular, os blocos do chão são trocados só na tela do jogador.
 */
public final class ClaimHighlights {

    /** Aparência de uma área: o bloco dos cantos, o do restante da borda e a cor do brilho. */
    public enum Style {
        SELECTION("DIAMOND_BLOCK", "DIAMOND_BLOCK", Color.AQUA),
        OWN("GLOWSTONE", "GOLD_BLOCK", Color.YELLOW),
        MEMBER("EMERALD_BLOCK", "LIME_CONCRETE", Color.LIME),
        SUBDIVISION("IRON_BLOCK", "WHITE_WOOL", Color.WHITE),
        OTHER("RED_NETHER_BRICKS", "NETHERRACK", Color.RED);

        private final ItemStack corner;
        private final ItemStack edge;
        private final Color glow;

        Style(String corner, String edge, Color glow) {
            this.corner = Objects.requireNonNull(Materials.item(corner));
            this.edge = Objects.requireNonNull(Materials.item(edge));
            this.glow = glow;
        }
    }

    /** @param color escolhida pelo dono, ou {@code null} para a do estilo; os cantos seguem o estilo */
    public record Outline(ClaimArea area, Style style, @Nullable ClaimColor color) {

        public Outline(ClaimArea area, Style style) {
            this(area, style, null);
        }
    }

    record Point(int x, int z) {
    }

    /** Distância entre os blocos no meio de um lado comprido. */
    private static final int EDGE_STEP = 10;
    /** Limite para um jogador cercado de terrenos não receber milhares de entidades. */
    private static final int MAX_BLOCKS = 400;
    private static final int GROUND_SEARCH = 64;
    private static final Duration NEXT_TICK = Duration.ofMillis(50);
    private static final boolean DISPLAYS = Api.has("org.bukkit.entity.BlockDisplay")
            && Api.has(World.class, "spawn", Location.class, Class.class, Consumer.class);

    /** @param fakes blocos que só mudaram na tela do jogador */
    private record Shown(List<Entity> blocks, Set<Block> fakes, BukkitTask expiration) {
    }

    private final Map<UUID, Shown> shown = new HashMap<>();
    private final Plugin plugin;
    private final Tasks tasks;
    private final Supplier<Settings> settings;

    public ClaimHighlights(Plugin plugin, Tasks tasks, Supplier<Settings> settings) {
        this.plugin = plugin;
        this.tasks = tasks;
        this.settings = settings;
    }

    /**
     * Mostra as áreas pelo tempo configurado, no lugar das que o jogador via antes. Onde as bordas
     * de duas áreas coincidem, aparece a primeira da lista.
     */
    public void show(Player player, Collection<Outline> outlines) {
        clear(player.getUniqueId());
        Settings.Highlight config = settings.get().highlight();
        if (config.duration().isZero()) {
            return;
        }
        List<Entity> blocks = new ArrayList<>();
        Map<Block, BlockLook> fakes = new HashMap<>();
        // O Geyser não mostra entidades de exibição.
        boolean fake = !DISPLAYS || BedrockPlayers.isBedrock(player.getUniqueId());
        Set<Point> used = new HashSet<>();
        Location viewer = player.getLocation();
        for (Outline outline : outlines) {
            if (outline.area().world().equals(viewer.getWorld().getUID())) {
                markers(outline.area(), viewer.getBlockX(), viewer.getBlockZ(), config.range()).forEach((point, corner) -> {
                    if (used.size() < MAX_BLOCKS && viewer.getWorld().isChunkLoaded(point.x() >> 4, point.z() >> 4)
                            && used.add(point)) {
                        Block ground = ground(viewer.getWorld(), point.x(), viewer.getBlockY(), point.z());
                        Style style = outline.style();
                        ClaimColor color = outline.color();
                        ItemStack edge = color == null ? style.edge : color.block();
                        BlockLook shape = Platform.current().look(corner ? style.corner : edge);
                        if (fake) {
                            fakes.put(ground, shape);
                        } else {
                            blocks.add(Displays.spawn(plugin, player, ground, shape,
                                    corner || color == null ? style.glow : color.glow()));
                        }
                    }
                });
            }
        }
        if (!used.isEmpty()) {
            Shown now = new Shown(blocks, fakes.keySet(),
                    tasks.later(config.duration(), () -> clear(player.getUniqueId())));
            shown.put(player.getUniqueId(), now);
            // Depois de um clique cancelado, o servidor manda o bloco de verdade de novo.
            tasks.later(NEXT_TICK, () -> {
                if (shown.get(player.getUniqueId()) == now) {
                    fakes.forEach((ground, shape) -> shape.show(player, ground.getLocation()));
                }
            });
        }
    }

    public void clear(UUID player) {
        Shown previous = shown.remove(player);
        if (previous != null) {
            previous.expiration().cancel();
            previous.blocks().forEach(Entity::remove);
            Player viewer = plugin.getServer().getPlayer(player);
            if (viewer != null) {
                previous.fakes().stream().filter(block -> block.getWorld().equals(viewer.getWorld()))
                        .forEach(block -> Platform.current().look(block).show(viewer, block.getLocation()));
            }
        }
    }

    public void clearAll() {
        List.copyOf(shown.keySet()).forEach(this::clear);
    }

    /** À parte porque as versões antigas não têm as classes que ela usa. */
    private static final class Displays {

        /** Um pouco maior que o bloco de verdade, para as faces não piscarem umas nas outras. */
        private static final float OVERLAP = 0.002F;
        private static final Display.Brightness FULL_BRIGHT = new Display.Brightness(15, 15);

        static Entity spawn(Plugin plugin, Player viewer, Block ground, BlockLook look, Color glow) {
            BlockDisplay block = ground.getWorld().spawn(ground.getLocation(), BlockDisplay.class, display -> {
                display.setVisibleByDefault(false);
                display.setPersistent(false);
                display.setBlock(((BlockLook.Named) look).data());
                display.setGlowing(true);
                display.setGlowColorOverride(glow);
                // Dentro de um bloco sólido não há luz: sem isto o destaque ficaria preto.
                display.setBrightness(FULL_BRIGHT);
                display.setTransformation(new Transformation(new Vector3f(-OVERLAP / 2), new Quaternionf(),
                        new Vector3f(1 + OVERLAP), new Quaternionf()));
            });
            viewer.showEntity(plugin, block);
            return block;
        }
    }

    /** O bloco do chão mais próximo da altura {@code startY}, para baixo ou para cima. */
    static Block ground(World world, int x, int startY, int z) {
        int start = Math.clamp(startY, Worlds.minHeight(world), world.getMaxHeight() - 1);
        Block block = world.getBlockAt(x, start, z);
        if (isGround(block)) {
            int top = Math.min(start + GROUND_SEARCH, world.getMaxHeight() - 1);
            while (block.getY() < top && isGround(world.getBlockAt(x, block.getY() + 1, z))) {
                block = world.getBlockAt(x, block.getY() + 1, z);
            }
            return block;
        }
        int bottom = Math.max(start - GROUND_SEARCH, Worlds.minHeight(world));
        while (block.getY() > bottom) {
            block = world.getBlockAt(x, block.getY() - 1, z);
            if (isGround(block)) {
                return block;
            }
        }
        // Só há vazio embaixo: fica na altura dos pés.
        return world.getBlockAt(x, Math.max(start - 1, Worlds.minHeight(world)), z);
    }

    private static boolean isGround(Block block) {
        return block.getType().isSolid() || block.isLiquid();
    }

    /**
     * Blocos da borda a até {@code range} blocos do centro em cada eixo: os cantos, os vizinhos
     * deles e um a cada {@value #EDGE_STEP} nos lados. O valor diz se o bloco é um canto.
     */
    static Map<Point, Boolean> markers(ClaimArea area, int centerX, int centerZ, int range) {
        Map<Point, Boolean> markers = new LinkedHashMap<>();
        List<Integer> xs = along(area.minX(), area.maxX(), centerX, range);
        List<Integer> zs = along(area.minZ(), area.maxZ(), centerZ, range);
        for (int x : new int[] {area.minX(), area.maxX()}) {
            for (int z : new int[] {area.minZ(), area.maxZ()}) {
                put(markers, x, z, true, centerX, centerZ, range);
            }
        }
        for (int x : xs) {
            put(markers, x, area.minZ(), false, centerX, centerZ, range);
            put(markers, x, area.maxZ(), false, centerX, centerZ, range);
        }
        for (int z : zs) {
            put(markers, area.minX(), z, false, centerX, centerZ, range);
            put(markers, area.maxX(), z, false, centerX, centerZ, range);
        }
        return markers;
    }

    /** Posições marcadas em um lado, sem os cantos. Só percorre o trecho que está perto. */
    private static List<Integer> along(int min, int max, int center, int range) {
        List<Integer> positions = new ArrayList<>();
        if (max - (long) min >= 2) {
            positions.add(min + 1);
            positions.add(max - 1);
        }
        long from = Math.max(min, (long) center - range);
        long steps = Math.max(1, Math.ceilDiv(from - min, (long) EDGE_STEP));
        for (long at = min + steps * EDGE_STEP; at < max && at <= (long) center + range; at += EDGE_STEP) {
            positions.add((int) at);
        }
        return positions;
    }

    private static void put(Map<Point, Boolean> markers, int x, int z, boolean corner,
                            int centerX, int centerZ, int range) {
        if (Math.abs((long) x - centerX) <= range && Math.abs((long) z - centerZ) <= range) {
            markers.putIfAbsent(new Point(x, z), corner);
        }
    }
}
