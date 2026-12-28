package br.com.terralix.teleport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;

/** Procura um lugar em que o jogador caiba, tenha chão e não se machuque. */
public final class SafeLocationFinder {

    private static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;
    /** Até onde os pés podem estar do chão, para valer em cima de lajes e tapetes. */
    private static final double MAX_GAP = 0.5;

    private static final Set<Material> DANGEROUS = Set.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.MAGMA_BLOCK, Material.CACTUS, Material.SWEET_BERRY_BUSH,
            Material.WITHER_ROSE, Material.POWDER_SNOW, Material.POINTED_DRIPSTONE, Material.COBWEB,
            Material.NETHER_PORTAL, Material.END_PORTAL, Material.END_GATEWAY);

    private final WorldAccess access;

    public SafeLocationFinder(WorldAccess access) {
        this.access = access;
    }

    /**
     * O próprio lugar, se for seguro, ou o mais perto dele. Os chunks já precisam estar
     * carregados.
     *
     * @param radius distância máxima em cada eixo
     */
    public Optional<Location> find(Location wanted, int radius) {
        if (isSafe(wanted)) {
            return Optional.of(wanted);
        }
        List<Location> candidates = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    candidates.add(new Location(wanted.getWorld(), wanted.getBlockX() + x + 0.5, wanted.getBlockY() + y,
                            wanted.getBlockZ() + z + 0.5, wanted.getYaw(), wanted.getPitch()));
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(wanted::distanceSquared));
        return candidates.stream().filter(this::isSafe).findFirst();
    }

    public boolean isSafe(Location at) {
        World world = at.getWorld();
        // No Nether, acima do teto de rocha não é lugar para ninguém.
        int top = world.getEnvironment() == World.Environment.NETHER
                ? world.getMinHeight() + world.getLogicalHeight() - 1
                : world.getMaxHeight();
        if (at.getY() < world.getMinHeight() || at.getY() + HEIGHT > top || !world.getWorldBorder().isInside(at)) {
            return false;
        }
        BoundingBox body = new BoundingBox(at.getX() - HALF_WIDTH, at.getY(), at.getZ() - HALF_WIDTH,
                at.getX() + HALF_WIDTH, at.getY() + HEIGHT, at.getZ() + HALF_WIDTH);
        BoundingBox floor = new BoundingBox(body.getMinX(), at.getY() - MAX_GAP, body.getMinZ(),
                body.getMaxX(), at.getY(), body.getMaxZ());
        return !touchesDanger(world, body, at.getY() - MAX_GAP)
                && !at.clone().add(0, HEIGHT - 0.2, 0).getBlock().isLiquid()
                && !access.collides(world, body)
                && access.collides(world, floor);
    }

    private static boolean touchesDanger(World world, BoundingBox body, double fromY) {
        for (int x = Location.locToBlock(body.getMinX()); x <= Location.locToBlock(body.getMaxX()); x++) {
            for (int y = Location.locToBlock(fromY); y <= Location.locToBlock(body.getMaxY()); y++) {
                for (int z = Location.locToBlock(body.getMinZ()); z <= Location.locToBlock(body.getMaxZ()); z++) {
                    if (DANGEROUS.contains(world.getBlockAt(x, y, z).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
