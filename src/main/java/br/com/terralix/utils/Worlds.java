package br.com.terralix.utils;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;

/** O tamanho de um mundo. Até a 1.16, todos iam de 0 a 256. */
public final class Worlds {

    private static final boolean MIN_HEIGHT = Api.has(World.class, "getMinHeight");
    private static final boolean CEILING = Api.has(World.class, "hasCeiling");
    private static final boolean BORDER = Api.has(WorldBorder.class, "isInside", Location.class);
    private static final int OLD_NETHER_ROOF = 128;

    private Worlds() {
    }

    public static int minHeight(World world) {
        return MIN_HEIGHT ? world.getMinHeight() : 0;
    }

    /** Até onde se constrói sem passar do teto de rocha, contando a partir da altura mínima. */
    public static int logicalHeight(World world) {
        if (CEILING) {
            return world.getLogicalHeight();
        }
        return hasCeiling(world) ? OLD_NETHER_ROOF : world.getMaxHeight();
    }

    public static boolean hasCeiling(World world) {
        return CEILING ? world.hasCeiling() : world.getEnvironment() == World.Environment.NETHER;
    }

    public static boolean isInsideBorder(Location at) {
        WorldBorder border = at.getWorld().getWorldBorder();
        if (BORDER) {
            return border.isInside(at);
        }
        double half = border.getSize() / 2;
        return Math.abs(at.getX() - border.getCenter().getX()) < half && Math.abs(at.getZ() - border.getCenter().getZ()) < half;
    }
}
