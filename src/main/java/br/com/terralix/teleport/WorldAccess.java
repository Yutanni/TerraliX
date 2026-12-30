package br.com.terralix.teleport;

import br.com.terralix.utils.Box;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** O que o teleporte pede ao servidor. Separado para os testes poderem simular. */
public interface WorldAccess {

    /** Carrega os chunks em volta, sem travar o servidor. */
    CompletableFuture<Void> load(Location center, int radius);

    /** Se algum bloco ou barco ocupa a caixa. */
    boolean collides(World world, Box box);

    /** @return falso se o servidor ou outro plugin recusou */
    CompletableFuture<Boolean> move(Player player, Location destination);
}
