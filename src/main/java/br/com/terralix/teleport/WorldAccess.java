package br.com.terralix.teleport;

import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/** O que o teleporte pede ao servidor. Separado para os testes poderem simular. */
public interface WorldAccess {

    /** Carrega os chunks em volta, sem travar o servidor. */
    CompletableFuture<Void> load(Location center, int radius);

    /** Se algum bloco ou barco ocupa a caixa. */
    boolean collides(World world, BoundingBox box);

    /** @return falso se o servidor ou outro plugin recusou */
    CompletableFuture<Boolean> move(Player player, Location destination);
}
