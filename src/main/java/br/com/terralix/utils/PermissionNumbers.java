package br.com.terralix.utils;

import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.PermissionAttachmentInfo;

/** Permissões que terminam em um número, como {@code terralix.homes.limite.10}. */
public final class PermissionNumbers {

    private PermissionNumbers() {
    }

    /** O maior número entre {@code minimum} e as permissões que o jogador tem com este começo. */
    public static int highest(Permissible player, String prefix, int minimum) {
        int highest = minimum;
        for (PermissionAttachmentInfo permission : player.getEffectivePermissions()) {
            if (permission.getValue() && permission.getPermission().startsWith(prefix)) {
                try {
                    highest = Math.max(highest, Integer.parseInt(permission.getPermission().substring(prefix.length())));
                } catch (NumberFormatException e) {
                    // Uma permissão com outro final não define um limite.
                }
            }
        }
        return highest;
    }
}
