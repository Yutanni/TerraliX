package br.com.terralix.teleport.home;

import java.time.Instant;
import java.util.UUID;

/** Uma ida a uma home, pelo dono ou por um amigo. */
public record HomeUse(String home, UUID player, Instant when) {
}
