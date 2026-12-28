package br.com.terralix.teleport.tpa;

import br.com.terralix.config.Settings;
import br.com.terralix.players.PlayerSettings;
import br.com.terralix.players.Preference;
import br.com.terralix.storage.Database;
import br.com.terralix.storage.Sql;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Pedidos de teleporte entre jogadores. Ficam na memória; o banco guarda só como terminaram. */
public final class TpaService implements Listener {

    /** Como um pedido termina. Os nomes são os do banco. */
    public enum Outcome { ACCEPTED, DENIED, CANCELLED, EXPIRED }

    public enum Problem { SELF, NOT_ACCEPTING, BLOCKED, DUPLICATED }

    private final List<TpaRequest> open = new ArrayList<>();
    private final PlayerSettings players;
    private final Database database;
    private final Supplier<Settings> settings;
    private final Logger logger;

    public TpaService(PlayerSettings players, Database database, Supplier<Settings> settings, Logger logger) {
        this.players = players;
        this.database = database;
        this.settings = settings;
        this.logger = logger;
    }

    /** Verifica se {@code requester} pode pedir algo a {@code target}, que está no servidor. */
    public Optional<Problem> check(UUID requester, UUID target) {
        if (requester.equals(target)) {
            return Optional.of(Problem.SELF);
        }
        if (players.hasBlocked(target, requester)) {
            return Optional.of(Problem.BLOCKED);
        }
        if (!players.isOn(target, Preference.TELEPORT_REQUESTS)) {
            return Optional.of(Problem.NOT_ACCEPTING);
        }
        return open.stream().anyMatch(r -> r.requester().equals(requester) && r.target().equals(target))
                ? Optional.of(Problem.DUPLICATED) : Optional.empty();
    }

    /** @throws IllegalArgumentException se {@link #check} recusar o pedido */
    public TpaRequest create(UUID requester, UUID target, boolean here) {
        Optional<Problem> problem = check(requester, target);
        if (problem.isPresent()) {
            throw new IllegalArgumentException("Pedido recusado: " + problem.get());
        }
        TpaRequest request = new TpaRequest(requester, target, here, Instant.now(),
                System.nanoTime() + settings.get().teleport().requestExpiration().toNanos());
        open.add(request);
        return request;
    }

    /** Pedidos sem resposta que o jogador recebeu, do mais novo para o mais antigo. */
    public List<TpaRequest> received(UUID target) {
        return open.stream().filter(r -> r.target().equals(target)).toList().reversed();
    }

    public List<TpaRequest> sent(UUID requester) {
        return open.stream().filter(r -> r.requester().equals(requester)).toList().reversed();
    }

    /** Encerra um pedido e grava como ele terminou. @return falso se ele já tinha terminado */
    public boolean resolve(TpaRequest request, Outcome outcome) {
        if (!open.remove(request)) {
            return false;
        }
        database.transaction(connection -> Sql.insert(connection, "INSERT INTO teleport_requests "
                        + "(requester_uuid, target_uuid, type, outcome, created_at, resolved_at) VALUES (?, ?, ?, ?, ?, ?)",
                request.requester(), request.target(), request.here() ? "TO_REQUESTER" : "TO_TARGET", outcome.name(),
                request.createdAt().toEpochMilli(), System.currentTimeMillis())).whenComplete((id, error) -> {
                    if (error != null) {
                        logger.log(Level.WARNING, "Um pedido de teleporte não entrou no histórico.", error);
                    }
                });
        return true;
    }

    /** Encerra os pedidos vencidos e os devolve, para quem pediu ser avisado. */
    public List<TpaRequest> expire() {
        long now = System.nanoTime();
        List<TpaRequest> expired = open.stream().filter(r -> now - r.expiresAt() >= 0).toList();
        expired.forEach(request -> resolve(request, Outcome.EXPIRED));
        return expired;
    }

    public void clear() {
        open.clear();
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        open.stream().filter(r -> r.involves(player)).toList().forEach(r -> resolve(r, Outcome.CANCELLED));
    }
}
