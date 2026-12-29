package br.com.terralix.admin.inactivity;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.admin.ClaimAdministration;
import br.com.terralix.admin.inactivity.Inactivity.Stage;
import br.com.terralix.admin.log.AuditLog;
import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.commands.Permissions;
import br.com.terralix.config.InactivitySettings;
import br.com.terralix.core.Context;
import br.com.terralix.core.SimpleModule;
import br.com.terralix.economy.rental.Rental;
import br.com.terralix.economy.rental.RentalService;
import br.com.terralix.platform.Platform;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.storage.Sql;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/**
 * Percebe terrenos cujo dono parou de jogar. Avisa duas vezes e depois entrega a decisão à
 * administração: o plugin nunca tira o terreno de ninguém sozinho.
 */
public final class InactivityService implements Listener {

    public static final String MODULE = "inatividade";

    private static final Duration CHECK_INTERVAL = Duration.ofHours(1);
    private static final Duration FIRST_CHECK = Duration.ofMinutes(1);
    private static final Duration NEXT_TICK = Duration.ofMillis(50);
    /** O servidor lê do disco a última visita de quem está fora, então são poucos por vez. */
    private static final int CLAIMS_PER_TICK = 2;

    /** O que o banco sabe de um terreno. */
    private record Row(long claim, Instant lastActivity, @Nullable Stage stage, Instant changedAt) {
    }

    private final Deque<Row> waiting = new ArrayDeque<>();
    private final List<BukkitTask> running = new ArrayList<>();
    private final Context context;
    private final RentalService rentals;
    private final MailService mail;
    private final ClaimAdministration administration;

    public InactivityService(Context context, RentalService rentals, MailService mail, ClaimAdministration administration) {
        this.context = context;
        this.rentals = rentals;
        this.mail = mail;
        this.administration = administration;
    }

    public SimpleModule module() {
        return new SimpleModule(MODULE, Set.of(ClaimsModule.ID), this::start, this::stop);
    }

    private void start() {
        context.listen(this);
        running.add(context.tasks().later(FIRST_CHECK, this::check));
        running.add(context.tasks().repeat(CHECK_INTERVAL, this::check));
        running.add(context.tasks().repeat(NEXT_TICK, this::reviewSome));
    }

    private void stop() {
        HandlerList.unregisterAll(this);
        running.forEach(BukkitTask::cancel);
        running.clear();
        waiting.clear();
    }

    private InactivitySettings settings() {
        return context.settings().get().inactivity();
    }

    // Presença

    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        seen(event.getPlayer());
        if (event.getPlayer().hasPermission(Permissions.ADMIN_INACTIVE)) {
            context.logFailure(list().thenAccept(all -> {
                long reviews = all.stream().filter(idle -> idle.stage() == Stage.REVIEW).count();
                if (reviews > 0) {
                    context.messages().get().send(event.getPlayer(), "inatividade.pendentes",
                            unparsed("quantidade", String.valueOf(reviews)));
                }
            }), "Falha ao procurar terrenos parados.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        seen(event.getPlayer());
    }

    /** Os terrenos que o jogador mantém ativos voltam ao começo. */
    private void seen(Player player) {
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        boolean members = settings().members();
        String theirs = "SELECT id FROM claims WHERE abandoned_at IS NULL AND (owner_uuid = ?"
                + (members ? " OR id IN (SELECT claim_id FROM claim_members WHERE player_uuid = ?)" : "") + ")";
        Object[] people = members ? new Object[] {id, id} : new Object[] {id};
        context.logFailure(context.write(connection -> {
            Sql.update(connection, "INSERT INTO claim_logs (claim_id, actor_uuid, action, created_at) "
                    + "SELECT claim_id, ?, 'INACTIVITY_ENDED', ? FROM claim_inactivity WHERE claim_id IN (" + theirs + ")",
                    with(people, id, now));
            Sql.update(connection, "DELETE FROM claim_inactivity WHERE claim_id IN (" + theirs + ")", people);
            return Sql.update(connection, "UPDATE claims SET last_activity_at = ? WHERE id IN (" + theirs + ")",
                    with(people, now));
        }), "Falha ao gravar a presença de " + player.getName() + ".");
    }

    private static Object[] with(Object[] last, Object... first) {
        return Stream.concat(Arrays.stream(first), Arrays.stream(last)).toArray();
    }

    // Verificação

    /** Procura os terrenos que passaram do primeiro prazo. Cada um é avaliado nos ticks seguintes. */
    public CompletableFuture<Void> check() {
        long limit = Instant.now().minus(settings().firstWarning()).toEpochMilli();
        CompletableFuture<Void> work = context.read(connection -> Sql.list(connection,
                "SELECT c.id, c.last_activity_at, i.stage, i.changed_at FROM claims c "
                        + "LEFT JOIN claim_inactivity i ON i.claim_id = c.id "
                        + "WHERE c.abandoned_at IS NULL AND c.last_activity_at < ?", InactivityService::row, limit))
                .thenAccept(rows -> {
                    waiting.clear();
                    waiting.addAll(rows);
                });
        context.logFailure(work, "Falha ao procurar terrenos parados.");
        return work;
    }

    private static Row row(ResultSet row) throws SQLException {
        String stage = row.getString(3);
        return new Row(row.getLong(1), Instant.ofEpochMilli(row.getLong(2)), stage == null ? null : Stage.valueOf(stage),
                Instant.ofEpochMilli(row.getLong(4)));
    }

    private void reviewSome() {
        for (int i = 0; i < CLAIMS_PER_TICK && !waiting.isEmpty(); i++) {
            Row row = waiting.poll();
            context.claims().byId(row.claim()).ifPresent(claim -> review(claim, row));
        }
    }

    private void review(Claim claim, Row row) {
        Instant now = Instant.now();
        Instant seen = lastSeen(claim, row.lastActivity());
        Stage next = next(row, seen, now);
        if (next == row.stage() && !seen.isAfter(row.lastActivity())) {
            return;
        }
        context.logFailure(context.write(connection -> {
            Sql.update(connection, "UPDATE claims SET last_activity_at = ? WHERE id = ?", seen.toEpochMilli(), claim.id());
            if (next != row.stage()) {
                set(connection, claim, next, null);
            }
            return (Void) null;
        }).thenRun(() -> {
            if (next != null && next != row.stage()) {
                announce(claim, next, Duration.between(seen, now));
            }
        }), "Falha ao gravar a inatividade do terreno " + claim.id() + ".");
    }

    /** O plugin só conhece as visitas desde que foi instalado; as anteriores estão com o servidor. */
    private Instant lastSeen(Claim claim, Instant known) {
        Stream<UUID> people = Stream.of(claim.owner());
        if (settings().members()) {
            Stream<UUID> tenants = claim.subdivisions().stream().map(rentals::rental).flatMap(Optional::stream).map(Rental::tenant);
            people = Stream.of(people, claim.members().keySet().stream(), tenants).flatMap(Function.identity());
        }
        return people.map(context.server()::getOfflinePlayer)
                .map(player -> player.isOnline() ? Instant.now() : Instant.ofEpochMilli(Platform.current().lastSeen(player)))
                .filter(known::isBefore).max(Comparator.naturalOrder()).orElse(known);
    }

    /**
     * Um passo por vez e nunca antes do intervalo entre dois avisos: quem ficou com o servidor
     * desligado ou acabou de ligar o módulo também recebe os dois avisos.
     */
    private @Nullable Stage next(Row row, Instant seen, Instant now) {
        InactivitySettings limits = settings();
        Duration idle = Duration.between(seen, now);
        Duration waited = Duration.between(row.changedAt(), now);
        Stage stage = row.stage();
        if (idle.compareTo(limits.firstWarning()) < 0) {
            return null;
        }
        if (stage == null || stage == Stage.KEPT && waited.compareTo(limits.firstWarning()) >= 0) {
            return Stage.FIRST_WARNING;
        }
        if (stage == Stage.FIRST_WARNING && idle.compareTo(limits.secondWarning()) >= 0
                && waited.compareTo(limits.secondWarning().minus(limits.firstWarning())) >= 0) {
            return Stage.SECOND_WARNING;
        }
        if (stage == Stage.SECOND_WARNING && idle.compareTo(limits.release()) >= 0
                && waited.compareTo(limits.release().minus(limits.secondWarning())) >= 0) {
            return Stage.REVIEW;
        }
        return stage;
    }

    private static void set(Connection connection, Claim claim, @Nullable Stage stage, @Nullable UUID actor)
            throws SQLException {
        Sql.update(connection, "DELETE FROM claim_inactivity WHERE claim_id = ?", claim.id());
        if (stage != null) {
            Sql.update(connection, "INSERT INTO claim_inactivity (claim_id, stage, changed_at) VALUES (?, ?, ?)",
                    claim.id(), stage.name(), System.currentTimeMillis());
        }
        AuditLog.insert(connection, new AuditLog.Entry(claim.id(), actor,
                "INACTIVITY_" + (stage == null ? "ENDED" : stage.name()), null, null));
    }

    private void announce(Claim claim, Stage stage, Duration idle) {
        TagResolver placeholders = TagResolver.resolver(unparsed("terreno", claim.name()),
                unparsed("dono", context.names().of(claim.owner())), unparsed("dias", String.valueOf(idle.toDays())),
                unparsed("id", String.valueOf(claim.id())));
        mail.notify(claim.owner(), "inatividade.aviso." + stage.id(), placeholders);
        if (stage == Stage.REVIEW) {
            context.server().getOnlinePlayers().stream().filter(p -> p.hasPermission(Permissions.ADMIN_INACTIVE))
                    .forEach(p -> context.messages().get().send(p, "inatividade.revisar", placeholders));
        }
    }

    // Decisões da administração

    /** Do parado há mais tempo para o mais recente. */
    public CompletableFuture<List<Inactivity>> list() {
        return context.read(connection -> Sql.list(connection,
                "SELECT c.id, c.last_activity_at, i.stage, i.changed_at FROM claim_inactivity i "
                        + "JOIN claims c ON c.id = i.claim_id WHERE c.abandoned_at IS NULL "
                        + "ORDER BY c.last_activity_at", InactivityService::row))
                .thenApply(rows -> rows.stream().flatMap(row -> context.claims().byId(row.claim()).stream()
                        .map(claim -> new Inactivity(claim, Objects.requireNonNull(row.stage()), row.lastActivity(),
                                row.changedAt()))).toList());
    }

    public CompletableFuture<Optional<Inactivity>> of(Claim claim) {
        return list().thenApply(all -> all.stream().filter(idle -> idle.claim().id() == claim.id()).findFirst());
    }

    public CompletableFuture<Void> keep(Claim claim, UUID admin) {
        return context.write(connection -> {
            set(connection, claim, Stage.KEPT, admin);
            return null;
        });
    }

    /** Tira o terreno do dono. Ele continua podendo ser restaurado pelo prazo dos abandonados. */
    public CompletableFuture<Void> release(Claim claim, UUID admin) {
        return administration.remove(claim, admin, "inatividade").thenRun(() ->
                mail.notify(claim.owner(), "inatividade.aviso.liberado", unparsed("terreno", claim.name()),
                        unparsed("dias", String.valueOf(context.settings().get().claims().keepAbandoned().toDays()))));
    }
}
