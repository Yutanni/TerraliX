package br.com.terralix.social.sign;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.subdivision.Subdivision;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.commands.Permissions;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.economy.Payments;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.permissions.ClaimRole;
import br.com.terralix.social.visit.ClaimDirectory;
import br.com.terralix.social.visit.VisitBook;
import br.com.terralix.social.visit.VisitTravel;
import br.com.terralix.utils.Durations;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Placas que mostram um terreno e respondem a um clique. O que cada placa é fica gravado nela, e o
 * texto acompanha as mudanças.
 */
public final class SignService implements Listener {

    public static final String MODULE = "placas";

    private enum Kind {
        /** Dados do terreno em que a placa está. */
        TERRENO("claim"),
        /** Leva a um terreno. */
        VISITAR("visit"),
        /** Aluga o subterreno em que a placa está. */
        ALUGUEL("rent");

        private final String english;

        Kind(String english) {
            this.english = english;
        }

        private String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        private static Optional<Kind> of(String line) {
            String word = line.strip();
            return Arrays.stream(values()).filter(kind -> word.equalsIgnoreCase("[" + kind.id() + "]")
                    || word.equalsIgnoreCase("[" + kind.english + "]")).findFirst();
        }
    }

    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(10);

    private final NamespacedKey kindKey;
    private final NamespacedKey claimKey;
    private final NamespacedKey subdivisionKey;
    /** Placas nos chunks carregados. */
    private final Set<Location> loaded = new HashSet<>();
    private final Context context;
    private final RentalService rentals;
    private final Payments payments;
    private final VisitBook visits;
    private final VisitTravel travel;
    private final ClaimDirectory directory;
    private final CommandSupport commands;

    private @Nullable BukkitTask refresh;

    public SignService(Context context, RentalService rentals, Payments payments, VisitBook visits, VisitTravel travel,
                       ClaimDirectory directory, CommandSupport commands) {
        this.context = context;
        this.rentals = rentals;
        this.payments = payments;
        this.visits = visits;
        this.travel = travel;
        this.directory = directory;
        this.commands = commands;
        this.kindKey = new NamespacedKey(context.plugin(), "placa");
        this.claimKey = new NamespacedKey(context.plugin(), "terreno");
        this.subdivisionKey = new NamespacedKey(context.plugin(), "subterreno");
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(VisitBook.MODULE), this::start, this::stop);
    }

    private void start() {
        context.listen(this);
        context.server().getWorlds().forEach(world -> Arrays.stream(world.getLoadedChunks()).forEach(this::load));
        refresh = context.tasks().repeat(REFRESH_INTERVAL, () -> List.copyOf(loaded).forEach(this::refresh));
    }

    private void stop() {
        HandlerList.unregisterAll(this);
        if (refresh != null) {
            refresh.cancel();
            refresh = null;
        }
        loaded.clear();
    }

    @EventHandler
    void onChunkLoad(ChunkLoadEvent event) {
        load(event.getChunk());
    }

    @EventHandler
    void onChunkUnload(ChunkUnloadEvent event) {
        loaded.removeIf(at -> at.getWorld().equals(event.getWorld()) && at.getBlockX() >> 4 == event.getChunk().getX()
                && at.getBlockZ() >> 4 == event.getChunk().getZ());
    }

    private void load(Chunk chunk) {
        for (BlockState state : chunk.getTileEntities(block -> Tag.ALL_SIGNS.isTagged(block.getType()), false)) {
            if (state instanceof Sign sign && sign.getPersistentDataContainer().has(kindKey)) {
                loaded.add(state.getLocation());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onWrite(SignChangeEvent event) {
        List<String> lines = event.lines().stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
        Optional<Kind> kind = Kind.of(lines.getFirst());
        // As informações aparecem na frente.
        if (kind.isEmpty() || event.getSide() != Side.FRONT) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission(Permissions.SIGN)) {
            context.messages().get().send(player, "placa.sem-permissao");
            return;
        }
        Location at = event.getBlock().getLocation();
        Claim here = context.claims().at(at);
        Claim claim;
        Subdivision subdivision = null;
        if (kind.get() == Kind.VISITAR) {
            List<Claim> found = directory.find(player, lines.get(1).strip());
            claim = found.size() == 1 ? found.getFirst() : null;
            if (claim == null) {
                context.messages().get().send(player, found.isEmpty() ? "visita.inexistente" : "placa.varios",
                        unparsed("terreno", lines.get(1)));
                return;
            }
        } else {
            claim = here;
            if (claim == null || !context.access().isAtLeast(player, claim, ClaimRole.ADMIN)) {
                context.messages().get().send(player, claim == null ? "terreno.fora" : "terreno.cargo-insuficiente");
                return;
            }
            if (kind.get() == Kind.ALUGUEL) {
                subdivision = claim.subdivisionAt(at.getBlockX(), at.getBlockY(), at.getBlockZ());
                if (subdivision == null) {
                    context.messages().get().send(player, "sub.fora");
                    return;
                }
            }
        }
        String kindId = kind.get().id();
        long claimId = claim.id();
        long subdivisionId = subdivision == null ? 0 : subdivision.id();
        // O jogo só grava o texto depois do evento.
        context.tasks().main().execute(() -> {
            if (at.getBlock().getState(false) instanceof Sign sign) {
                PersistentDataContainer data = sign.getPersistentDataContainer();
                data.set(kindKey, PersistentDataType.STRING, kindId);
                data.set(claimKey, PersistentDataType.LONG, claimId);
                data.set(subdivisionKey, PersistentDataType.LONG, subdivisionId);
                sign.update();
                loaded.add(at);
                refresh(at);
                context.messages().get().send(player, "placa.criada");
            }
        });
    }

    /** Antes da proteção: clicar na placa não mexe em nada, então vale para qualquer um. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || !loaded.contains(block.getLocation())
                || !(block.getState(false) instanceof Sign sign)) {
            return;
        }
        Optional<Kind> kind = kindOf(sign);
        if (kind.isEmpty()) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        Optional<Claim> claim = claimOf(sign);
        if (claim.isEmpty()) {
            context.messages().get().send(player, "placa.sem-terreno");
            return;
        }
        switch (kind.get()) {
            case VISITAR -> travel.visit(player, claim.get());
            case TERRENO -> commands.runAt(player, new CommandSupport.Focus(claim.get().id(), null), "terreno info");
            case ALUGUEL -> commands.runAt(player, new CommandSupport.Focus(claim.get().id(), subdivisionOf(sign)),
                    "terreno aluguel alugar");
        }
    }

    private Optional<Kind> kindOf(Sign sign) {
        String id = sign.getPersistentDataContainer().get(kindKey, PersistentDataType.STRING);
        return Arrays.stream(Kind.values()).filter(kind -> kind.id().equals(id)).findFirst();
    }

    private Optional<Claim> claimOf(Sign sign) {
        return context.claims().byId(sign.getPersistentDataContainer().getOrDefault(claimKey, PersistentDataType.LONG, 0L));
    }

    private long subdivisionOf(Sign sign) {
        return sign.getPersistentDataContainer().getOrDefault(subdivisionKey, PersistentDataType.LONG, 0L);
    }

    private void refresh(Location at) {
        if (!(at.getBlock().getState(false) instanceof Sign sign) || kindOf(sign).isEmpty()) {
            loaded.remove(at);
            return;
        }
        List<Component> lines = text(kindOf(sign).get(), sign);
        SignSide front = sign.getSide(Side.FRONT);
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            changed |= !front.line(i).equals(lines.get(i));
            front.line(i, lines.get(i));
        }
        if (changed) {
            sign.update();
        }
    }

    /** As quatro linhas, do messages.yml. */
    private List<Component> text(Kind kind, Sign sign) {
        Optional<Claim> claim = claimOf(sign);
        if (claim.isEmpty()) {
            return lines("vazia");
        }
        TagResolver common = TagResolver.resolver(unparsed("terreno", claim.get().name()),
                unparsed("dono", context.names().of(claim.get().owner())),
                unparsed("visitantes", String.valueOf(visits.stats(claim.get()).visitors())));
        if (kind != Kind.ALUGUEL) {
            return lines(kind.id(), common);
        }
        Optional<Subdivision> subdivision = claim.get().subdivision(subdivisionOf(sign));
        if (subdivision.isEmpty()) {
            return lines("vazia");
        }
        TagResolver place = TagResolver.resolver(common, unparsed("subterreno", subdivision.get().name()));
        Optional<Rental> rental = rentals.rental(subdivision.get());
        if (rental.isPresent()) {
            return lines("alugado", place, unparsed("inquilino", context.names().of(rental.get().tenant())));
        }
        return rentals.offer(subdivision.get()).map(offer -> lines("aluguel", place,
                        unparsed("preco", payments.format(offer.price())), unparsed("prazo", Durations.text(offer.period()))))
                .orElseGet(() -> lines("sem-oferta", place));
    }

    private List<Component> lines(String kind, TagResolver... placeholders) {
        return IntStream.rangeClosed(1, 4)
                .mapToObj(line -> context.messages().get().get("placa." + kind + ".linha-" + line, placeholders)).toList();
    }
}
