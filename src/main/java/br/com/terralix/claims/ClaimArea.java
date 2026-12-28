package br.com.terralix.claims;

import java.util.UUID;

/** Retângulo de um mundo, da base ao topo. Os quatro limites fazem parte da área. */
public record ClaimArea(UUID world, int minX, int minZ, int maxX, int maxZ) {

    public ClaimArea {
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("Limites invertidos");
        }
    }

    /** Área entre dois cantos opostos, em qualquer ordem. */
    public static ClaimArea between(UUID world, int x1, int z1, int x2, int z2) {
        return new ClaimArea(world, Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
    }

    /** Lado no eixo X. É {@code long} porque dois cantos distantes estouram um {@code int}. */
    public long width() {
        return (long) maxX - minX + 1;
    }

    /** Lado no eixo Z. */
    public long length() {
        return (long) maxZ - minZ + 1;
    }

    public long blocks() {
        return width() * length();
    }

    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public boolean overlaps(ClaimArea other) {
        return world.equals(other.world)
                && minX <= other.maxX && maxX >= other.minX
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }
}
