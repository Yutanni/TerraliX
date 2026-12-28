package br.com.terralix.teleport.home;

import br.com.terralix.config.Settings;
import br.com.terralix.players.PlayerCache;
import br.com.terralix.social.activity.Activities;
import br.com.terralix.social.activity.Activity;
import br.com.terralix.utils.PermissionNumbers;
import br.com.terralix.utils.Place;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Regras das homes. As de quem está no servidor ficam na memória, e só mudam depois que o banco
 * confirma. Deve ser usado na thread principal.
 */
public final class HomeService {

    public static final int MAX_DESCRIPTION_LENGTH = 100;

    /** Só o que o comando aceita sem aspas. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,24}");

    private static final String LIMIT_PERMISSION = "terralix.homes.limite.";

    private final HomeRepository repository;
    private final PlayerCache<List<Home>> cache;
    private final Supplier<Settings> settings;
    private final Executor mainThread;
    private final Activities activities;
    /** Homes que o banco ainda não confirmou, para dois pedidos juntos não passarem do limite. */
    private final Map<UUID, Integer> creating = new HashMap<>();

    public HomeService(Plugin plugin, HomeRepository repository, Supplier<Settings> settings, Executor mainThread,
                       Activities activities) {
        this.repository = repository;
        this.cache = new PlayerCache<>(plugin, repository::ownedBy, mainThread);
        this.settings = settings;
        this.mainThread = mainThread;
        this.activities = activities;
    }

    void start() {
        cache.start();
    }

    void stop() {
        cache.stop();
        creating.clear();
    }

    /** Falso por um instante, logo que o jogador entra. */
    public boolean isLoaded(UUID owner) {
        return cache.get(owner).isPresent();
    }

    /** As homes de quem está no servidor, em ordem alfabética. */
    public List<Home> of(UUID owner) {
        return cache.get(owner).orElse(List.of());
    }

    public Optional<Home> find(UUID owner, String name) {
        return of(owner).stream().filter(home -> home.name().equalsIgnoreCase(name)).findFirst();
    }

    /** A home para onde vai quem não diz o nome: a principal ou a única. */
    public Optional<Home> main(UUID owner) {
        List<Home> homes = of(owner);
        return homes.size() == 1 ? Optional.of(homes.getFirst()) : homes.stream().filter(Home::primary).findFirst();
    }

    /** O maior entre o limite do config.yml e as permissões {@code terralix.homes.limite.<número>}. */
    public int limit(Player player) {
        return PermissionNumbers.highest(player, LIMIT_PERMISSION, settings.get().teleport().homeLimit());
    }

    public boolean hasRoom(Player player) {
        return of(player.getUniqueId()).size() + creating.getOrDefault(player.getUniqueId(), 0) < limit(player);
    }

    public static boolean isValidName(String name) {
        return NAME.matcher(name).matches();
    }

    /** O chamador já verificou o nome, a repetição e o limite. */
    public CompletableFuture<Home> create(Player player, String name) {
        UUID owner = player.getUniqueId();
        creating.merge(owner, 1, Integer::sum);
        return repository.insert(owner, name, Place.of(player.getLocation())).handleAsync((home, error) -> {
            creating.computeIfPresent(owner, (id, count) -> count == 1 ? null : count - 1);
            if (error != null) {
                throw new CompletionException(error);
            }
            cache.update(owner, homes -> sorted(Stream.concat(homes.stream(), Stream.of(home))));
            activities.record(Activity.HOME_CREATED, owner);
            return home;
        }, mainThread);
    }

    public CompletableFuture<Void> move(Home home, Location place) {
        return change(home, repository.move(home.id(), Place.of(place)), h -> h.withPlace(Place.of(place)));
    }

    public CompletableFuture<Void> rename(Home home, String name) {
        return change(home, repository.rename(home.id(), name), h -> h.withName(name));
    }

    public CompletableFuture<Void> describe(Home home, String description) {
        return change(home, repository.describe(home.id(), description), h -> h.withDescription(description));
    }

    public CompletableFuture<Void> share(Home home, UUID player, boolean shared) {
        return change(home, repository.share(home.id(), player, shared), h -> h.withShared(player, shared));
    }

    public CompletableFuture<Void> setPrimary(Home home) {
        return repository.setPrimary(home.owner(), home.id()).thenRunAsync(() -> cache.update(home.owner(),
                homes -> homes.stream().map(h -> h.withPrimary(h.id() == home.id())).toList()), mainThread);
    }

    public CompletableFuture<Void> delete(Home home) {
        return repository.delete(home.id()).thenRunAsync(() -> cache.update(home.owner(),
                homes -> homes.stream().filter(h -> h.id() != home.id()).toList()), mainThread);
    }

    /** Homes que outras pessoas compartilharam com o jogador. */
    public CompletableFuture<List<Home>> sharedWith(UUID player) {
        return repository.sharedWith(player).thenApplyAsync(Function.identity(), mainThread);
    }

    public CompletableFuture<List<HomeUse>> uses(UUID owner, int limit) {
        return repository.uses(owner, limit).thenApplyAsync(Function.identity(), mainThread);
    }

    CompletableFuture<Void> recordUse(Home home, UUID player) {
        return repository.recordUse(home.id(), player);
    }

    private CompletableFuture<Void> change(Home home, CompletableFuture<Void> saving, UnaryOperator<Home> change) {
        return saving.thenRunAsync(() -> cache.update(home.owner(),
                homes -> sorted(homes.stream().map(h -> h.id() == home.id() ? change.apply(h) : h))), mainThread);
    }

    private static List<Home> sorted(Stream<Home> homes) {
        return homes.sorted(Comparator.comparing(Home::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }
}
