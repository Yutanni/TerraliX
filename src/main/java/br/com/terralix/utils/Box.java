package br.com.terralix.utils;

/** Um espaço no mundo. O servidor só tem o dele a partir da 1.13. */
public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

    public boolean overlaps(Box other) {
        return minX < other.maxX && maxX > other.minX && minY < other.maxY && maxY > other.minY
                && minZ < other.maxZ && maxZ > other.minZ;
    }
}
