package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.selection.ClaimHighlights;
import br.com.terralix.core.Context;
import br.com.terralix.realestate.ListingService.Offer;
import br.com.terralix.social.visit.VisitTravel;
import br.com.terralix.storage.Sql;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.utils.Durations;
import br.com.terralix.utils.Place;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Visitas guiadas: levam alguém a um terreno anunciado, por tempo limitado e sem deixar mexer em nada, e
 * trazem de volta. O lugar de antes fica no banco, para valer mesmo que a pessoa saia ou o servidor caia.
 * Usado na thread principal.
 */
public final class GuidedVisits implements Listener {

    /** Faltando este tempo, a pessoa é avisada. */
    private static final Duration WARNING = Duration.ofSeconds(10);

    /**
     * @param from  onde a pessoa estava antes
     * @param point o último ponto de vista mostrado, ou 0 para a entrada
     */
    private record Tour(long claim, Place from, Instant endsAt, int point, boolean warned) {
    }

    private final Map<UUID, Tour> tours = new HashMap<>();
    /** Para onde levar quem saiu do servidor no meio de uma visita. */
    private final Map<UUID, Place> returns = new HashMap<>();
    private final Context context;
    private final Market market;
    private final VisitTravel travel;
    private final TeleportService teleports;
    private final ClaimHighlights highlights;

    GuidedVisits(Context context, Market market, VisitTravel travel, TeleportService teleports, ClaimHighlights highlights) {
        this.context = context;
        this.market = market;
        this.travel = travel;
        this.teleports = teleports;
        this.highlights = highlights;
    }

    void activate() {
        context.database().query(connection -> Sql.list(connection, "SELECT * FROM property_visits", row ->
                Map.entry(EstateRepository.uuid(row, "player_uuid"), EstateRepository.place(row)))).join()
                .forEach(saved -> returns.put(saved.getKey(), saved.getValue()));
        // Quem já está no servidor, depois de um reload.
        context.server().getOnlinePlayers().forEach(this::bringBack);
    }

    void deactivate() {
        tours.keySet().forEach(context.access()::stopViewing);
        tours.clear();
        returns.clear();
    }

    public boolean isTouring(Player player) {
        return tours.containsKey(player.getUniqueId());
    }

    /** Vai para um ponto de vista, ou para a entrada com {@code point} 0. Também troca de ponto durante a visita. */
    public void start(Player player, Offer offer, int point) {
        Claim claim = offer.claim();
        if (context.access().isBarred(player, claim)) {
            send(player, "teleporte.recusado.bloqueado", unparsed("terreno", claim.name()));
            return;
        }
        List<Place> points = offer.listing().points();
        int chosen = Math.clamp(point, 0, points.size());
        Place place = chosen == 0 ? points.isEmpty() ? null : points.getFirst() : points.get(chosen - 1);
        int shown = place == null ? 0 : Math.max(1, chosen);
        Tour current = tours.get(player.getUniqueId());
        if (current != null && current.claim() == claim.id()) {
            if (place != null) {
                teleports.start(player, Trip.to(TeleportKind.VISIT, () -> place.in(context.server())).force().then(() -> {
                    tours.computeIfPresent(player.getUniqueId(), (id, tour) ->
                            new Tour(tour.claim(), tour.from(), tour.endsAt(), shown, tour.warned()));
                    show(player, offer, shown);
                }));
            }
            return;
        }
        Place from = current == null ? Place.of(player.getLocation()) : current.from();
        travel.tour(player, claim, place, () -> arrive(player, offer, from, shown));
    }

    private void arrive(Player player, Offer offer, Place from, int point) {
        UUID id = player.getUniqueId();
        Duration time = market.settings().visitTime();
        tours.put(id, new Tour(offer.claim().id(), from, Instant.now().plus(time), point, false));
        context.access().startViewing(id, offer.claim());
        context.logFailure(context.write(connection -> Sql.update(connection, "INSERT OR REPLACE INTO property_visits "
                        + "(player_uuid, claim_id, world_uuid, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", id,
                offer.claim().id(), from.world(), from.x(), from.y(), from.z(), from.yaw(), from.pitch())),
                "Falha ao gravar a visita de " + player.getName() + ".");
        send(player, "imobiliaria.visita.comecou", unparsed("titulo", ListingService.title(offer.claim(), offer.listing())),
                unparsed("tempo", Durations.text(time)), unparsed("id", String.valueOf(offer.claim().id())));
        show(player, offer, point);
    }

    private void show(Player player, Offer offer, int point) {
        highlights.show(player, List.of(new ClaimHighlights.Outline(offer.claim().area(), ClaimHighlights.Style.MEMBER)));
        int points = offer.listing().points().size();
        if (points > 1) {
            send(player, "imobiliaria.visita.ponto", unparsed("ponto", String.valueOf(point)),
                    unparsed("pontos", String.valueOf(points)), unparsed("id", String.valueOf(offer.claim().id())),
                    unparsed("proximo", String.valueOf(point % points + 1)));
        }
    }

    /** Termina a visita e traz a pessoa de volta. @return falso se ela não estava em uma */
    public boolean stop(Player player) {
        Tour tour = tours.get(player.getUniqueId());
        if (tour == null) {
            return false;
        }
        finish(player.getUniqueId());
        goBack(player, tour.from());
        return true;
    }

    private void goBack(Player player, Place from) {
        teleports.start(player, Trip.to(TeleportKind.VISIT, () -> from.in(context.server())).force()
                .then(() -> send(player, "imobiliaria.visita.acabou")));
    }

    /** Esquece a visita sem levar a pessoa a lugar nenhum. */
    private void finish(UUID player) {
        tours.remove(player);
        returns.remove(player);
        context.access().stopViewing(player);
        highlights.clear(player);
        context.logFailure(context.write(connection ->
                Sql.update(connection, "DELETE FROM property_visits WHERE player_uuid = ?", player)),
                "Falha ao apagar a visita de " + player + ".");
    }

    /** Confere a cada segundo quem saiu do terreno e quem ficou sem tempo. */
    void review(Instant now) {
        for (Map.Entry<UUID, Tour> entry : List.copyOf(tours.entrySet())) {
            Player player = context.server().getPlayer(entry.getKey());
            Tour tour = entry.getValue();
            if (player == null) {
                continue;
            }
            Claim here = context.claims().at(player.getLocation());
            boolean outside = here == null || here.id() != tour.claim();
            if (player.isDead() || outside && isFar(player, tour)) {
                // Morreu ou foi para outro lugar por outro teleporte: já não há de onde voltar.
                finish(entry.getKey());
            } else if (outside || !tour.endsAt().isAfter(now) || market.listing(tour.claim()).isEmpty()) {
                stop(player);
            } else if (!tour.warned() && tour.endsAt().isBefore(now.plus(WARNING))) {
                tours.put(entry.getKey(), new Tour(tour.claim(), tour.from(), tour.endsAt(), tour.point(), true));
                send(player, "imobiliaria.visita.acabando", unparsed("tempo", Durations.text(WARNING)));
            }
        }
    }

    /** Quem saiu andando ainda está perto da divisa; mais longe do que isso, só com outro teleporte. */
    private boolean isFar(Player player, Tour tour) {
        return context.claims().near(player.getLocation(), 64).stream().noneMatch(claim -> claim.id() == tour.claim());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Tour tour = tours.remove(id);
        if (tour != null) {
            context.access().stopViewing(id);
            returns.put(id, tour.from());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        CompletableFuture.runAsync(() -> bringBack(event.getPlayer()), context.tasks().main());
    }

    private void bringBack(Player player) {
        Place from = returns.get(player.getUniqueId());
        if (from != null && player.isOnline()) {
            finish(player.getUniqueId());
            goBack(player, from);
        }
    }

    private void send(Player player, String key, TagResolver... placeholders) {
        context.messages().get().send(player, key, placeholders);
    }
}
