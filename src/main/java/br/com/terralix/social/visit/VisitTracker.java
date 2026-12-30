package br.com.terralix.social.visit;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.config.Messages;
import br.com.terralix.config.SocialSettings;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.platform.Platform;
import br.com.terralix.players.Preference;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.utils.Actors;
import br.com.terralix.utils.Moves;
import br.com.terralix.utils.Sounds;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.jspecify.annotations.Nullable;

/**
 * Percebe quem entra e quem sai dos terrenos: impede a entrada de bloqueados, mostra os avisos e
 * registra as visitas.
 */
public final class VisitTracker implements Listener {

    /** @param visiting falso para quem faz parte do terreno e para a administração invisível às visitas */
    private record Inside(long claim, Instant since, boolean visiting) {
    }

    private static final Duration FADE_IN = Duration.ofMillis(250);
    private static final Duration STAY = Duration.ofMillis(2_250);
    private static final Duration FADE_OUT = Duration.ofMillis(500);

    private final Map<UUID, Inside> inside = new HashMap<>();
    /** Terreno em que cada jogador entra mesmo bloqueado, porque a administração mandou. */
    private final Map<UUID, Long> letIn = new HashMap<>();
    /** Quando cada jogador saiu dos terrenos por onde passou há pouco, para o aviso não se repetir na divisa. */
    private final Map<UUID, Map<Long, Instant>> justLeft = new HashMap<>();
    private final Context context;
    private final VisitBook book;
    private final TeleportService teleports;

    public VisitTracker(Context context, VisitBook book, TeleportService teleports) {
        this.context = context;
        this.book = book;
        this.teleports = teleports;
    }

    void start() {
        context.listen(this);
        context.server().getOnlinePlayers().forEach(player -> arrive(player, context.claims().at(player.getLocation())));
    }

    /** Quem está em um terreno agora tem a visita gravada até aqui. */
    void stop() {
        HandlerList.unregisterAll(this);
        List.copyOf(inside.keySet()).forEach(this::leave);
        letIn.clear();
    }

    /** Deixa o jogador entrar uma vez em um terreno que o bloqueou. */
    public void letIn(UUID player, Claim claim) {
        letIn.put(player, claim.id());
    }

    /** Jogadores que estão em um terreno sem fazer parte dele. */
    public List<UUID> visitorsAt(Claim claim) {
        return inside.entrySet().stream().filter(e -> e.getValue().claim() == claim.id() && e.getValue().visiting())
                .map(Map.Entry::getKey).toList();
    }

    private boolean isKeptOut(Player player, @Nullable Claim claim) {
        return claim != null && context.access().isBarred(player, claim)
                && !Objects.equals(letIn.get(player.getUniqueId()), claim.id());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onMove(PlayerMoveEvent event) {
        if (!Moves.changedBlock(event)) {
            return;
        }
        Claim to = context.claims().at(event.getTo());
        // Quem já está dentro pode andar, para conseguir sair.
        if (isKeptOut(event.getPlayer(), to) && !to.equals(context.claims().at(event.getFrom()))) {
            event.setCancelled(true);
            keepOut(event.getPlayer(), to);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onMoved(PlayerMoveEvent event) {
        if (Moves.changedBlock(event)) {
            update(event.getPlayer(), context.claims().at(event.getTo()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        Claim to = context.claims().at(event.getTo());
        if (isKeptOut(event.getPlayer(), to)) {
            event.setCancelled(true);
            keepOut(event.getPlayer(), to);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleported(PlayerTeleportEvent event) {
        update(event.getPlayer(), context.claims().at(event.getTo()));
    }

    /** O jogo não avisa quando o passageiro de um veículo anda, só quando o veículo anda. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onVehicleMove(VehicleMoveEvent event) {
        for (Entity passenger : Actors.passengers(event.getVehicle())) {
            if (passenger instanceof Player player) {
                Claim to = context.claims().at(event.getTo());
                if (isKeptOut(player, to) && !to.equals(context.claims().at(event.getFrom()))) {
                    event.getVehicle().eject();
                    player.teleport(event.getFrom());
                    keepOut(player, to);
                } else {
                    update(player, to);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onRespawn(PlayerRespawnEvent event) {
        update(event.getPlayer(), context.claims().at(event.getRespawnLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        Claim claim = context.claims().at(event.getPlayer().getLocation());
        if (isKeptOut(event.getPlayer(), claim)) {
            eject(event.getPlayer(), claim);
        } else {
            arrive(event.getPlayer(), claim);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        leave(event.getPlayer().getUniqueId());
        letIn.remove(event.getPlayer().getUniqueId());
        justLeft.remove(event.getPlayer().getUniqueId());
    }

    private void keepOut(Player player, Claim claim) {
        Platform.current().actionBar(player, context.messages().get().get("visita.bloqueado", unparsed("terreno", claim.name())));
    }

    /** Leva para a divisa mais próxima quem acabou de ser bloqueado. */
    public void eject(Player player, Claim claim) {
        Location at = player.getLocation();
        if (!claim.equals(context.claims().at(at)) || !isKeptOut(player, claim)) {
            return;
        }
        Location outside = outside(claim.area(), at);
        keepOut(player, claim);
        teleports.start(player, Trip.to(TeleportKind.VISIT, () -> {
            outside.setY(outside.getWorld().getHighestBlockYAt(outside) + 1);
            return Optional.of(context.claims().at(outside) == null ? outside : outside.getWorld().getSpawnLocation());
        }).force());
    }

    static Location outside(ClaimArea area, Location at) {
        int x = at.getBlockX();
        int z = at.getBlockZ();
        int west = x - area.minX();
        int east = area.maxX() - x;
        int north = z - area.minZ();
        int south = area.maxZ() - z;
        int nearest = Math.min(Math.min(west, east), Math.min(north, south));
        int newX = nearest == west ? area.minX() - 2 : nearest == east ? area.maxX() + 2 : x;
        int newZ = newX != x ? z : nearest == north ? area.minZ() - 2 : area.maxZ() + 2;
        return new Location(at.getWorld(), newX + 0.5, at.getY(), newZ + 0.5, at.getYaw(), at.getPitch());
    }

    private void update(Player player, @Nullable Claim claim) {
        Inside current = inside.get(player.getUniqueId());
        if (current == null ? claim == null : claim != null && current.claim() == claim.id()) {
            return;
        }
        leave(player.getUniqueId());
        if (claim == null || !Objects.equals(letIn.get(player.getUniqueId()), claim.id())) {
            letIn.remove(player.getUniqueId());
        }
        if (claim == null && context.players().isOn(player.getUniqueId(), Preference.ENTRY_NOTICE)) {
            Platform.current().actionBar(player, context.messages().get().get("visita.saiu"));
        }
        arrive(player, claim);
    }

    private void arrive(Player player, @Nullable Claim claim) {
        if (claim == null) {
            return;
        }
        boolean visiting = claim.roleOf(player.getUniqueId()) == ClaimRole.VISITOR
                && player.getGameMode() != GameMode.SPECTATOR && !context.access().isBypassing(player);
        inside.put(player.getUniqueId(), new Inside(claim.id(), Instant.now(), visiting));
        Messages texts = context.messages().get();
        if (context.players().isOn(player.getUniqueId(), Preference.ENTRY_NOTICE)) {
            tellEntered(player, claim, visiting);
        }
        String welcome = claim.visiting().welcome();
        if (welcome != null && !claim.isOwnedBy(player.getUniqueId())) {
            texts.send(player, "visita.boas-vindas", unparsed("terreno", claim.name()), unparsed("texto", welcome),
                    unparsed("jogador", player.getName()));
        }
        Player host = context.server().getPlayer(claim.owner());
        if (visiting && host != null && host.canSee(player)
                && context.players().isOn(claim.owner(), Preference.VISIT_NOTICE)) {
            texts.send(host, "visita.dono-avisado", unparsed("jogador", player.getName()), unparsed("terreno", claim.name()));
        }
    }

    /** O terreno de outra pessoa é anunciado no meio da tela; o próprio, só acima da barra de itens. */
    private void tellEntered(Player player, Claim claim, boolean visiting) {
        SocialSettings.EntryNotice notice = context.settings().get().social().entry();
        Messages texts = context.messages().get();
        TagResolver about = TagResolver.resolver(unparsed("terreno", claim.name()),
                unparsed("dono", context.names().of(claim.owner())));
        Instant left = justLeft.getOrDefault(player.getUniqueId(), Map.of()).get(claim.id());
        boolean repeated = left != null && left.plus(notice.repeat()).isAfter(Instant.now());
        if (!visiting || repeated) {
            Platform.current().actionBar(player, texts.get("visita.entrou", about));
            return;
        }
        if (notice.title()) {
            // Só quando o dono ligou o PvP: onde o servidor inteiro permite lutar, isso não é novidade.
            boolean danger = Boolean.TRUE.equals(claim.flags().get(ClaimFlag.PVP))
                    && context.settings().get().flags().isOn(claim, ClaimFlag.PVP);
            Platform.current().title(player, texts.get("visita.titulo", about),
                    texts.get(danger ? "visita.subtitulo-pvp" : "visita.subtitulo", about), FADE_IN, STAY, FADE_OUT);
        } else {
            Platform.current().actionBar(player, texts.get("visita.entrou", about));
        }
        if (notice.sound()) {
            Sounds.play(player, 0.6f, 1.2f, "BLOCK_NOTE_BLOCK_CHIME", "BLOCK_NOTE_CHIME", "BLOCK_NOTE_PLING", "NOTE_PLING");
        }
    }

    private void rememberLeaving(UUID player, long claim) {
        Instant now = Instant.now();
        Instant old = now.minus(context.settings().get().social().entry().repeat());
        Map<Long, Instant> claims = justLeft.computeIfAbsent(player, id -> new HashMap<>());
        claims.values().removeIf(at -> at.isBefore(old));
        claims.put(claim, now);
    }

    private void leave(UUID player) {
        Inside left = inside.remove(player);
        if (left != null) {
            rememberLeaving(player, left.claim());
        }
        if (left == null || !left.visiting()) {
            return;
        }
        Instant now = Instant.now();
        if (Duration.between(left.since(), now).compareTo(context.settings().get().social().minStay()) >= 0) {
            book.add(new Visit(left.claim(), player, left.since(), now));
        }
    }
}
