package br.com.terralix.claims.subdivision;

import br.com.terralix.claims.ClaimArea;
import br.com.terralix.permissions.PermissionRules;
import java.util.UUID;

/**
 * Uma região dentro de um terreno, com altura própria e permissões próprias. Imutável.
 *
 * @param restricted se só o proprietário, os administradores e quem tem regra aqui podem agir
 * @param leased     se está alugada: só quem tem regra individual aqui pode agir, e nem o proprietário
 *                   mexe no que é do inquilino
 */
public record Subdivision(long id, String name, Box box, boolean restricted, boolean leased, PermissionRules rules) {

    /** Os seis limites fazem parte da região. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        /** Alturas que significam "até a base" e "até o topo" do mundo, sejam quais forem. */
        public static final int BOTTOM = Integer.MIN_VALUE;
        public static final int TOP = Integer.MAX_VALUE;

        public Box {
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                throw new IllegalArgumentException("Limites invertidos");
            }
        }

        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        public boolean overlaps(Box other) {
            return minY <= other.maxY && maxY >= other.minY && sharesColumn(other);
        }

        /** Se as duas dividem alguma coluna, ainda que em alturas diferentes. */
        boolean sharesColumn(Box other) {
            return minX <= other.maxX && maxX >= other.minX && minZ <= other.maxZ && maxZ >= other.minZ;
        }

        public Box withHeight(int newMinY, int newMaxY) {
            return new Box(minX, newMinY, minZ, maxX, newMaxY, maxZ);
        }

        public boolean isInside(ClaimArea area) {
            return minX >= area.minX() && maxX <= area.maxX() && minZ >= area.minZ() && maxZ <= area.maxZ();
        }

        /** O retângulo da região, sem a altura. */
        public ClaimArea area(UUID world) {
            return new ClaimArea(world, minX, minZ, maxX, maxZ);
        }
    }

    public Subdivision withName(String newName) {
        return new Subdivision(id, newName, box, restricted, leased, rules);
    }

    public Subdivision withBox(Box newBox) {
        return new Subdivision(id, name, newBox, restricted, leased, rules);
    }

    public Subdivision withRestricted(boolean newRestricted) {
        return new Subdivision(id, name, box, newRestricted, leased, rules);
    }

    public Subdivision withRules(PermissionRules newRules) {
        return new Subdivision(id, name, box, restricted, leased, newRules);
    }

    public Subdivision withLeased(boolean newLeased) {
        return new Subdivision(id, name, box, restricted, newLeased, rules);
    }
}
