package br.com.terralix.utils;

import java.util.List;
import java.util.Set;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Item;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Slime;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.jspecify.annotations.Nullable;

/** Descobre quem está por trás de uma entidade e quais entidades são protegidas. */
public final class Actors {

    private static final int MAX_DEPTH = 5;
    private static final boolean PASSENGERS = Api.has(Entity.class, "getPassengers");
    private static final boolean CLOUDS = Api.has("org.bukkit.entity.AreaEffectCloud");
    private static final boolean LIGHTNING_CAUSE = Api.has(LightningStrike.class, "getCausingPlayer");
    private static final boolean ENEMIES = Api.has("org.bukkit.entity.Enemy");
    /** Os que não são {@link Monster}, para as versões que não dizem quem é inimigo. */
    private static final Set<String> OTHER_ENEMIES = Set.of("PHANTOM", "SHULKER", "HOGLIN", "ENDER_DRAGON");

    private Actors() {
    }

    /**
     * O jogador responsável por uma entidade: quem atirou a flecha, acendeu a TNT, é dono do lobo
     * ou está montado no cavalo. {@code null} se não houver ou se ele não estiver no servidor.
     */
    public static @Nullable Player responsible(@Nullable Entity entity) {
        return responsible(entity, 0);
    }

    private static @Nullable Player responsible(@Nullable Entity entity, int depth) {
        if (entity == null || depth > MAX_DEPTH) {
            return null;
        }
        if (entity instanceof Player player) {
            return player;
        }
        for (Entity passenger : passengers(entity)) {
            if (passenger instanceof Player rider) {
                return rider;
            }
        }
        Object cause = switch (entity) {
            case Projectile projectile -> projectile.getShooter();
            case TNTPrimed tnt -> tnt.getSource();
            case LightningStrike lightning -> LIGHTNING_CAUSE ? lightning.getCausingPlayer() : null;
            case Tameable pet -> pet.getOwner();
            default -> isCloud(entity) ? ((AreaEffectCloud) entity).getSource() : null;
        };
        return cause instanceof Entity source ? responsible(source, depth + 1) : null;
    }

    /** Tudo menos jogadores, monstros e coisas passageiras, como itens no chão e flechas. */
    public static boolean isProtected(Entity entity) {
        return !(entity instanceof Player || isEnemy(entity) || entity instanceof Projectile
                || entity instanceof Item || entity instanceof ExperienceOrb || entity instanceof TNTPrimed
                || entity instanceof FallingBlock || entity instanceof LightningStrike
                || isCloud(entity));
    }

    private static boolean isCloud(Entity entity) {
        return CLOUDS && entity instanceof AreaEffectCloud;
    }

    /** Monstros e outras criaturas que atacam. */
    public static boolean isEnemy(Entity entity) {
        return ENEMIES ? entity instanceof Enemy : entity instanceof Monster || entity instanceof Slime
                || entity instanceof Ghast || OTHER_ENEMIES.contains(entity.getType().name());
    }

    /** Até a 1.11, só um por vez. */
    @SuppressWarnings("deprecation")
    public static List<Entity> passengers(Entity entity) {
        if (PASSENGERS) {
            return entity.getPassengers();
        }
        return entity.getPassenger() == null ? List.of() : List.of(entity.getPassenger());
    }

    /** O bicho de estimação ou a montaria domada continua do dono em qualquer terreno. */
    public static boolean isOwnPet(Player player, Entity entity) {
        return entity instanceof Tameable pet && pet.getOwner() != null && player.getUniqueId().equals(pet.getOwner().getUniqueId());
    }
}
