package br.com.terralix.utils;

import br.com.terralix.platform.Platform;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;

/**
 * Converte entre nomes e UUIDs sem consultar a internet. Só conhece quem já entrou no servidor.
 * Use na thread principal.
 */
public final class PlayerNames {

    /** O servidor pode ler do disco o nome de quem está fora, então cada um é lido uma vez. */
    private final Map<UUID, String> offline = new HashMap<>();
    private final Server server;

    public PlayerNames(Server server) {
        this.server = server;
    }

    /** O nome do jogador, ou o UUID se o servidor não o conhece. */
    public String of(UUID id) {
        Player player = server.getPlayer(id);
        if (player != null) {
            offline.put(id, player.getName());
            return player.getName();
        }
        return offline.computeIfAbsent(id, unknown -> {
            String name = server.getOfflinePlayer(unknown).getName();
            return name == null ? unknown.toString() : name;
        });
    }

    /** Procura um jogador que está ou já esteve no servidor. */
    public Optional<UUID> find(String name) {
        Player player = server.getPlayerExact(name);
        if (player != null) {
            return Optional.of(player.getUniqueId());
        }
        OfflinePlayer known = Platform.current().known(name);
        return known == null || !known.hasPlayedBefore() ? Optional.empty() : Optional.of(known.getUniqueId());
    }

    /** Procura primeiro entre {@code candidates}, que o servidor pode já ter tirado do cache. */
    public Optional<UUID> find(String name, Collection<UUID> candidates) {
        return candidates.stream().filter(id -> of(id).equalsIgnoreCase(name)).findFirst().or(() -> find(name));
    }
}
