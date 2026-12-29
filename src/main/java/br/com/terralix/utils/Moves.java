package br.com.terralix.utils;

import org.bukkit.Location;
import org.bukkit.event.player.PlayerMoveEvent;

/** O evento de movimento acontece até quando o jogador só vira a cabeça. */
public final class Moves {

    private Moves() {
    }

    /** Se o jogador passou de um bloco para outro. */
    public static boolean changedBlock(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        return to != null && (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY()
                || from.getBlockZ() != to.getBlockZ() || !from.getWorld().equals(to.getWorld()));
    }
}
