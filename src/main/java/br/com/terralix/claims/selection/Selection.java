package br.com.terralix.claims.selection;

import br.com.terralix.claims.ClaimArea;
import java.util.UUID;
import org.bukkit.block.Block;

/** O primeiro canto que um jogador marcou. O segundo não é guardado: ele já cria o terreno. */
public record Selection(UUID world, int x, int z) {

    static Selection at(Block block) {
        return new Selection(block.getWorld().getUID(), block.getX(), block.getZ());
    }

    /** Área entre este canto e um bloco do mesmo mundo. */
    ClaimArea to(Block opposite) {
        return ClaimArea.between(world, x, z, opposite.getX(), opposite.getZ());
    }

    /** O próprio canto, como uma área de um bloco. */
    ClaimArea area() {
        return new ClaimArea(world, x, z, x, z);
    }
}
