package br.com.terralix.integration;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;

/** Outro lugar que guarda o que aconteceu com os blocos e precisa saber do que o TerraliX muda sozinho. */
@FunctionalInterface
public interface BlockHistory {

    /** @param author quem pediu a mudança */
    void changed(UUID author, Location at, BlockData before, BlockData after);
}
