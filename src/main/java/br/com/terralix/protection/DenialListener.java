package br.com.terralix.protection;

import br.com.terralix.claims.Claim;
import br.com.terralix.permissions.ClaimAction;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Fica sabendo quando a proteção impede um jogador. */
@FunctionalInterface
public interface DenialListener {

    void denied(Player player, Claim claim, Location location, ClaimAction action);
}
