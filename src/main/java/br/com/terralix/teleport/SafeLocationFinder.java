package br.com.terralix.teleport;

import br.com.terralix.utils.Box;
import br.com.terralix.utils.Materials;
import br.com.terralix.utils.Worlds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/** Procura um lugar em que o jogador caiba, tenha chão e não se machuque. */
public final class SafeLocationFinder {

    private static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;
    /** Até onde os pés podem estar do chão, para valer em cima de lajes e tapetes. */
    private static final double MAX_GAP = 0.5;

    private static final Set<Material> DANGEROUS = Materials.matching("(STATIONARY_)?LAVA|(SOUL_)?FIRE"
            + "|(SOUL_)?CAMPFIRE|MAGMA(_BLOCK)?|CACTUS|SWEET_BERRY_BUSH|WITHER_ROSE|POWDER_SNOW|POINTED_DRIPSTONE|COBWEB|WEB"
            + "|((NETHER|END|ENDER)_)?PORTAL|END_GATEWAY");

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
                ? Worlds.minHeight(world) + Worlds.logicalHeight(world) - 1
                : world.getMaxHeight();
        if (at.getY() < Worlds.minHeight(world) || at.getY() + HEIGHT > top || !Worlds.isInsideBorder(at)) {
            return false;
        }
        Box body = new Box(at.getX() - HALF_WIDTH, at.getY(), at.getZ() - HALF_WIDTH,
                at.getX() + HALF_WIDTH, at.getY() + HEIGHT, at.getZ() + HALF_WIDTH);
        Box floor = new Box(body.minX(), at.getY() - MAX_GAP, body.minZ(),
                body.maxX(), at.getY(), body.maxZ());
        return !touchesDanger(world, body, at.getY() - MAX_GAP)
                && !at.clone().add(0, HEIGHT - 0.2, 0).getBlock().isLiquid()
                && !access.collides(world, body)
                && access.collides(world, floor);
    }

    private static boolean touchesDanger(World world, Box body, double fromY) {
        for (int x = Location.locToBlock(body.minX()); x <= Location.locToBlock(body.maxX()); x++) {
            for (int y = Location.locToBlock(fromY); y <= Location.locToBlock(body.maxY()); y++) {
                for (int z = Location.locToBlock(body.minZ()); z <= Location.locToBlock(body.maxZ()); z++) {
                    if (DANGEROUS.contains(world.getBlockAt(x, y, z).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
