package br.com.terralix.economy.rental;

import br.com.terralix.claims.subdivision.Subdivision;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.Inventory;

/** Acha os baús de um lugar. Separado para os testes poderem simular. */
public interface ContainerAccess {

    /** Um inventário de verdade, e não uma cópia. */
    record Container(Location at, Inventory inventory) {
    }

    /** Carrega um chunk e devolve, na thread principal, o que guarda itens nele dentro da caixa. */
    CompletableFuture<List<Container>> containers(World world, Subdivision.Box box, int chunkX, int chunkZ);
}
