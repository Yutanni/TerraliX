package br.com.terralix.teleport.warp;

import br.com.terralix.utils.Place;
import java.time.Duration;
import org.bukkit.Material;
import org.bukkit.permissions.Permissible;
import org.jspecify.annotations.Nullable;

/**
 * Um lugar público criado pela administração.
 *
 * @param icon       item que aparece no menu, ou {@code null} para o comum
 * @param permission quem pode usar, ou {@code null} para todos
 * @param cooldown   intervalo entre dois usos; zero para o intervalo comum
 */
public record Warp(long id, String name, String description, @Nullable Material icon, @Nullable String permission,
                   double cost, Duration cooldown, Place place) {

    Warp withPlace(Place newPlace) {
        return new Warp(id, name, description, icon, permission, cost, cooldown, newPlace);
    }

    Warp withDescription(String newDescription) {
        return new Warp(id, name, newDescription, icon, permission, cost, cooldown, place);
    }

    Warp withIcon(Material newIcon) {
        return new Warp(id, name, description, newIcon, permission, cost, cooldown, place);
    }

    Warp withPermission(@Nullable String newPermission) {
        return new Warp(id, name, description, icon, newPermission, cost, cooldown, place);
    }

    Warp withCost(double newCost) {
        return new Warp(id, name, description, icon, permission, newCost, cooldown, place);
    }

    Warp withCooldown(Duration newCooldown) {
        return new Warp(id, name, description, icon, permission, cost, newCooldown, place);
    }

    public boolean isOpenTo(Permissible player) {
        return permission == null || player.hasPermission(permission);
    }
}
