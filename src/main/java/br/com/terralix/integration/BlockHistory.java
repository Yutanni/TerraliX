package br.com.terralix.integration;

import br.com.terralix.platform.BlockLook;
import java.util.UUID;
import org.bukkit.Location;

/** Outro lugar que guarda o que aconteceu com os blocos e precisa saber do que o TerraliX muda sozinho. */
@FunctionalInterface
public interface BlockHistory {

    /** @param author quem pediu a mudança */
    void changed(UUID author, Location at, BlockLook before, BlockLook after);
}
