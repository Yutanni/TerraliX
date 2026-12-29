package br.com.terralix.utils;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.jspecify.annotations.Nullable;

/** Descobre quem está por trás de uma entidade e quais entidades são protegidas. */
public final class Actors {

    private static final int MAX_DEPTH = 5;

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
        for (Entity passenger : entity.getPassengers()) {
            if (passenger instanceof Player rider) {
                return rider;
            }
        }
        Object cause = switch (entity) {
            case Projectile projectile -> projectile.getShooter();
            case TNTPrimed tnt -> tnt.getSource();
            case AreaEffectCloud cloud -> cloud.getSource();
            case LightningStrike lightning -> lightning.getCausingPlayer();
            case Tameable pet -> pet.getOwner();
            default -> null;
        };
        return cause instanceof Entity source ? responsible(source, depth + 1) : null;
    }

    /** Tudo menos jogadores, monstros e coisas passageiras, como itens no chão e flechas. */
    public static boolean isProtected(Entity entity) {
        return !(entity instanceof Player || entity instanceof Enemy || entity instanceof Projectile
                || entity instanceof Item || entity instanceof ExperienceOrb || entity instanceof TNTPrimed
                || entity instanceof FallingBlock || entity instanceof LightningStrike
                || entity instanceof AreaEffectCloud);
    }

    /** O bicho de estimação ou a montaria domada continua do dono em qualquer terreno. */
    public static boolean isOwnPet(Player player, Entity entity) {
        return entity instanceof Tameable pet && pet.getOwner() != null && player.getUniqueId().equals(pet.getOwner().getUniqueId());
    }
}
