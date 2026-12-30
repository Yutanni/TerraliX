package br.com.terralix.social.visit;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.config.Messages;
import br.com.terralix.core.Context;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.teleport.TeleportKind;
import br.com.terralix.teleport.TeleportService;
import br.com.terralix.teleport.Trip;
import br.com.terralix.teleport.WorldAccess;
import br.com.terralix.utils.Place;
import br.com.terralix.utils.Worlds;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Leva visitantes aos terrenos e cuida dos pedidos de visita. */
public final class VisitTravel {

    private record Request(long claim, UUID visitor) {
    }

    /** Até onde procurar o chão em mundos com teto, como o Nether. */
    private static final int CEILING_MARGIN = 8;

    private final Map<Request, Instant> requests = new HashMap<>();
    private final Context context;
    private final TeleportService teleports;
    private final WorldAccess world;

    public VisitTravel(Context context, TeleportService teleports, WorldAccess world) {
        this.context = context;
        this.teleports = teleports;
        this.world = world;
    }

    void clear() {
        requests.clear();
    }

    /** Vai até o terreno, pede autorização ou explica por que não dá. */
    public void visit(Player player, Claim claim) {
        visit(player, claim, false);
    }

    /** Como uma visita, mas a pessoa pode se mexer dentro do bloco do portal enquanto espera. */
    public void enterPortal(Player player, Claim claim) {
        visit(player, claim, true);
    }

    private void visit(Player player, Claim claim, boolean portal) {
        if (context.access().isBarred(player, claim)) {
            send(player, "teleporte.recusado.bloqueado", unparsed("terreno", claim.name()));
        } else if (context.access().mayArrive(player, claim, null)) {
            go(player, claim, null, portal);
        } else if (claim.visiting().mode() == VisitRules.Mode.REQUEST) {
            ask(player, claim);
        } else {
            send(player, "visita.fechado", unparsed("terreno", claim.name()));
        }
    }

    /** @param host quem autorizou, ou {@code null} se o terreno já estava aberto para a pessoa */
    public void go(Player player, Claim claim, @Nullable UUID host) {
        go(player, claim, host, false);
    }

    private void go(Player player, Claim claim, @Nullable UUID host, boolean portal) {
        Trip trip = Trip.to(TeleportKind.VISIT, () -> arrival(claim)).hostedBy(host)
                .then(() -> send(player, "visita.chegou", unparsed("terreno", claim.name())));
        start(player, claim, portal ? trip.movingInBlock() : trip);
    }

    /**
     * Leva alguém para conhecer um terreno que está à venda, mesmo fechado. As outras regras dos teleportes
     * continuam valendo.
     *
     * @param point onde chegar, ou {@code null} para a entrada
     */
    public void tour(Player player, Claim claim, @Nullable Place point, Runnable arrived) {
        start(player, claim, Trip.to(TeleportKind.VISIT, () -> point == null ? arrival(claim) : point.in(context.server()))
                .hostedBy(claim.owner()).then(arrived));
    }

    /** Leva alguém ao terreno passando por cima de tudo. */
    public void force(Player player, Claim claim, Runnable arrived) {
        start(player, claim, Trip.to(TeleportKind.VISIT, () -> arrival(claim)).force().then(arrived));
    }

    private void start(Player player, Claim claim, Trip trip) {
        World where = context.server().getWorld(claim.area().world());
        if (where == null) {
            send(player, "teleporte.recusado.destino");
            return;
        }
        // A altura do chão só é conhecida com o chunk carregado.
        Location center = center(claim, where);
        context.logFailure(world.load(center, 0).thenRunAsync(() -> {
            if (player.isOnline()) {
                teleports.start(player, trip);
            }
        }, context.tasks().main()), "Falha ao preparar a visita ao terreno " + claim.id() + ".");
    }

    private static Location center(Claim claim, World where) {
        ClaimArea area = claim.area();
        return new Location(where, Math.floorDiv((long) area.minX() + area.maxX(), 2) + 0.5, where.getSeaLevel(),
                Math.floorDiv((long) area.minZ() + area.maxZ(), 2) + 0.5);
    }

    /** O ponto de entrada escolhido pelo dono ou, se não houver, o chão no centro. */
    private Optional<Location> arrival(Claim claim) {
        Place entry = claim.visiting().entry();
        if (entry != null && claim.area().contains((int) Math.floor(entry.x()), (int) Math.floor(entry.z()))) {
            return entry.in(context.server());
        }
        World where = context.server().getWorld(claim.area().world());
        if (where == null) {
            return Optional.empty();
        }
        Location center = center(claim, where);
        if (!Worlds.hasCeiling(where)) {
            center.setY(where.getHighestBlockYAt(center) + 1);
            return Optional.of(center);
        }
        for (int y = Worlds.minHeight(where) + Worlds.logicalHeight(where) - CEILING_MARGIN; y > Worlds.minHeight(where); y--) {
            Block feet = where.getBlockAt(center.getBlockX(), y, center.getBlockZ());
            if (feet.isEmpty() && feet.getRelative(BlockFace.UP).isEmpty() && feet.getRelative(BlockFace.DOWN).getType().isSolid()) {
                center.setY(y);
                return Optional.of(center);
            }
        }
        return Optional.empty();
    }

    // Pedidos

    private void ask(Player visitor, Claim claim) {
        Instant now = Instant.now();
        requests.values().removeIf(now::isAfter);
        Request request = new Request(claim.id(), visitor.getUniqueId());
        if (requests.containsKey(request)) {
            send(visitor, "visita.pedido.repetido", unparsed("terreno", claim.name()));
            return;
        }
        List<Player> hosts = hosts(claim);
        if (hosts.isEmpty()) {
            send(visitor, "visita.pedido.ninguem", unparsed("terreno", claim.name()));
            return;
        }
        Duration expiry = context.settings().get().social().requestExpiry();
        requests.put(request, now.plus(expiry));
        send(visitor, "visita.pedido.enviado", unparsed("terreno", claim.name()),
                unparsed("segundos", String.valueOf(expiry.toSeconds())));
        String arguments = visitor.getName() + " " + claim.id();
        Messages texts = context.messages().get();
        hosts.forEach(host -> send(host, "visita.pedido.recebido", unparsed("jogador", visitor.getName()),
                unparsed("terreno", claim.name()),
                component("aceitar", texts.get("tpa.botao-aceitar")
                        .clickEvent(ClickEvent.runCommand("/terreno visita aceitar " + arguments))),
                component("recusar", texts.get("tpa.botao-recusar")
                        .clickEvent(ClickEvent.runCommand("/terreno visita recusar " + arguments)))));
    }

    /** Quem está no servidor e pode autorizar uma visita. */
    public List<Player> hosts(Claim claim) {
        return Stream.concat(Stream.of(claim.owner()), claim.members().entrySet().stream()
                        .filter(entry -> entry.getValue().isAtLeast(ClaimRole.MODERATOR)).map(Map.Entry::getKey))
                .map(context.server()::getPlayer).filter(Objects::nonNull).toList();
    }

    /** Responde um pedido. O jogador que responde já foi verificado. */
    public void answer(Player host, String visitorName, Claim claim, boolean accepted) {
        Player visitor = context.server().getPlayerExact(visitorName);
        Instant expiresAt = visitor == null ? null : requests.remove(new Request(claim.id(), visitor.getUniqueId()));
        if (expiresAt == null || Instant.now().isAfter(expiresAt)) {
            send(host, "visita.pedido.inexistente");
            return;
        }
        send(host, accepted ? "visita.pedido.aceitou" : "visita.pedido.recusou", unparsed("jogador", visitor.getName()));
        if (accepted) {
            go(visitor, claim, host.getUniqueId());
        } else {
            send(visitor, "visita.pedido.foi-recusado", unparsed("terreno", claim.name()));
        }
    }

    private void send(Player player, String key, TagResolver... placeholders) {
        context.messages().get().send(player, key, placeholders);
    }
}
