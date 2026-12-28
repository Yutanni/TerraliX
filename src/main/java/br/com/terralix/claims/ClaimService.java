package br.com.terralix.claims;

import br.com.terralix.config.Language;
import br.com.terralix.config.Settings;
import br.com.terralix.storage.SqlWork;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * Regras dos terrenos. Todos os métodos devem ser chamados na thread principal, e os futuros
 * devolvidos também terminam nela.
 *
 * <p>O índice em memória só muda depois que o banco confirma. Assim, uma falha de gravação nunca
 * deixa no jogo um terreno que sumiria no próximo reinício.
 */
public final class ClaimService {

    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} _'-]{0,31}");

    /** Já há uma alteração do terreno esperando o banco. Basta tentar de novo. */
    public static final class BusyException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    public static boolean isBusy(Throwable error) {
        return error instanceof BusyException || error instanceof CompletionException && error.getCause() instanceof BusyException;
    }

    /**
     * Área ou nome que o banco ainda não confirmou.
     *
     * @param claim terreno que vai ocupar a área, ou 0 se é um terreno a mais para {@code owner}
     */
    private record Reservation(long claim, UUID owner, ClaimArea area, String name) {
    }

    private final ClaimIndex index = new ClaimIndex();
    private final List<Reservation> reservations = new ArrayList<>();
    private final Set<Long> changing = new HashSet<>();
    /** Terrenos pelos quais alguém já deu dinheiro, como em um leilão: até lá, eles não mudam de tamanho nem de dono. */
    private final Set<Long> pledged = new HashSet<>();
    /** Terrenos a mais que cada jogador comprou. */
    private final Map<UUID, Integer> extraClaims = new HashMap<>();
    private final ClaimRepository repository;
    private final BlockBalance balances;
    private final Supplier<Settings> settings;
    private final Function<UUID, @Nullable String> worldNames;
    private final Executor mainThread;

    private boolean active;

    public ClaimService(ClaimRepository repository, BlockBalance balances, Supplier<Settings> settings,
                        Function<UUID, @Nullable String> worldNames, Executor mainThread) {
        this.repository = repository;
        this.balances = balances;
        this.settings = settings;
        this.worldNames = worldNames;
        this.mainThread = mainThread;
    }

    /**
     * Carrega todos os terrenos, bloqueando até terminar. Bloquear é intencional: nenhum evento
     * roda antes de a proteção conhecer os terrenos.
     */
    void activate() {
        List<Claim> claims = repository.loadAll().join();
        index.clear();
        claims.forEach(index::put);
        extraClaims.clear();
        extraClaims.putAll(repository.loadExtraClaims().join());
        active = true;
    }

    void deactivate() {
        active = false;
        index.clear();
        pledged.clear();
    }

    /** Falso quando o módulo de terrenos está desligado. */
    public boolean isActive() {
        return active;
    }

    public @Nullable Claim at(Block block) {
        return index.at(block.getWorld().getUID(), block.getX(), block.getZ());
    }

    public @Nullable Claim at(Location location) {
        return index.at(location.getWorld().getUID(), location.getBlockX(), location.getBlockZ());
    }

    public Optional<Claim> byId(long id) {
        return index.byId(id);
    }

    public Collection<Claim> all() {
        return index.all();
    }

    /** Terrenos de um jogador, do mais antigo para o mais novo. */
    public List<Claim> ownedBy(UUID owner) {
        return index.all().stream()
                .filter(claim -> claim.isOwnedBy(owner))
                .sorted(Comparator.comparingLong(Claim::id))
                .toList();
    }

    /** Terrenos a até {@code distance} blocos em cada eixo. */
    public List<Claim> near(Location location, int distance) {
        int x = location.getBlockX();
        int z = location.getBlockZ();
        return overlapping(new ClaimArea(location.getWorld().getUID(),
                x - distance, z - distance, x + distance, z + distance));
    }

    public List<Claim> overlapping(ClaimArea area) {
        return List.copyOf(index.overlapping(area));
    }

    public int usedBlocks(UUID owner) {
        return (int) Math.min(Integer.MAX_VALUE, ownedBy(owner).stream().mapToLong(c -> c.area().blocks()).sum()
                + pending(owner).mapToLong(r -> r.area().blocks()).sum());
    }

    /** Quantos terrenos o jogador pode ter, contando os que comprou. */
    public int maxClaims(UUID owner) {
        return settings.get().claims().maxClaims() + extraClaims(owner);
    }

    public int extraClaims(UUID owner) {
        return extraClaims.getOrDefault(owner, 0);
    }

    /** Se a soma dos terrenos de cada jogador tem limite. */
    public boolean hasBalances() {
        return balances.isActive();
    }

    /** Quantos blocos o jogador pode somar, se {@link #hasBalances()}. O espaço comprado para um terreno conta a mais. */
    public long balance(UUID owner) {
        return balances.total(owner) + boughtForClaims(owner);
    }

    public long boughtForClaims(UUID owner) {
        return ownedBy(owner).stream().mapToLong(c -> c.extras().area()).sum();
    }

    /** Quantos blocos do saldo estão em uso. */
    public long spentBlocks(UUID owner) {
        return ownedBy(owner).stream().filter(this::usesBalance).mapToLong(c -> c.area().blocks()).sum()
                + pending(owner).mapToLong(r -> r.area().blocks()).sum();
    }

    /** Um terreno de um nível sem limite de área não gasta saldo: ele cresce à vontade. */
    public boolean usesBalance(Claim claim) {
        return settings.get().level(claim.level()).maxArea() != Settings.Level.UNLIMITED;
    }

    /** Verifica se {@code owner} pode ter mais um terreno no mundo, em qualquer lugar dele. */
    public Optional<ClaimProblem> check(UUID owner, UUID world) {
        if (!allowsWorld(world)) {
            return Optional.of(ClaimProblem.WORLD_NOT_ALLOWED);
        }
        if (ownedBy(owner).size() + pending(owner).count() >= maxClaims(owner)) {
            return Optional.of(ClaimProblem.TOO_MANY_CLAIMS);
        }
        return Optional.empty();
    }

    /** Verifica se {@code owner} pode criar um terreno em {@code area}. */
    public Optional<ClaimProblem> check(UUID owner, ClaimArea area) {
        Optional<ClaimProblem> anywhere = check(owner, area.world());
        if (anywhere.isPresent()) {
            return anywhere;
        }
        // O tamanho vem antes da sobreposição, que percorre os chunks: limita o trabalho dela.
        if (isTooNarrow(area)) {
            return Optional.of(ClaimProblem.TOO_NARROW);
        }
        if (!settings.get().level(1).allowsArea(area.blocks())) {
            return Optional.of(ClaimProblem.TOO_LARGE);
        }
        if (exceedsBalance(owner, area.blocks())) {
            return Optional.of(ClaimProblem.OVER_BALANCE);
        }
        return isFree(area, 0) ? Optional.empty() : Optional.of(ClaimProblem.OVERLAPS);
    }

    public boolean isPledged(Claim claim) {
        return pledged.contains(claim.id());
    }

    /** Impede que o terreno mude de tamanho ou de dono, a não ser por {@link #sell} ou pela administração. */
    public void setPledged(long claim, boolean value) {
        if (value) {
            pledged.add(claim);
        } else {
            pledged.remove(claim);
        }
    }

    /** Verifica se o terreno pode passar a ocupar {@code area}. Diminuir não depende de limites. */
    public Optional<ClaimProblem> checkResize(Claim claim, ClaimArea area) {
        if (isPledged(claim)) {
            return Optional.of(ClaimProblem.PLEDGED);
        }
        long growth = area.blocks() - claim.area().blocks();
        if (growth > 0) {
            if (!allowsWorld(area.world())) {
                return Optional.of(ClaimProblem.WORLD_NOT_ALLOWED);
            }
            if (!settings.get().limits(claim).allowsArea(area.blocks())) {
                return Optional.of(ClaimProblem.TOO_LARGE);
            }
            if (usesBalance(claim) && exceedsBalance(claim.owner(), growth)) {
                return Optional.of(ClaimProblem.OVER_BALANCE);
            }
        }
        return checkPlace(claim, area);
    }

    /** O que nem a administração pode ignorar ao mudar o tamanho de um terreno. */
    public Optional<ClaimProblem> checkPlace(Claim claim, ClaimArea area) {
        if (isTooNarrow(area)) {
            return Optional.of(ClaimProblem.TOO_NARROW);
        }
        if (!claim.subdivisions().stream().allMatch(s -> s.box().isInside(area))) {
            return Optional.of(ClaimProblem.CUTS_SUBDIVISION);
        }
        return isFree(area, claim.id()) ? Optional.empty() : Optional.of(ClaimProblem.OVERLAPS);
    }

    /** Verifica se {@code newOwner} pode receber o terreno. */
    public Optional<ClaimProblem> checkTransfer(Claim claim, UUID newOwner) {
        if (isPledged(claim)) {
            return Optional.of(ClaimProblem.PLEDGED);
        }
        return checkRoom(newOwner, claim)
                .or(() -> isNameTaken(newOwner, claim.name(), claim) ? Optional.of(ClaimProblem.NAME_TAKEN) : Optional.empty());
    }

    /** Se os limites do jogador deixam que ele receba o terreno. */
    public Optional<ClaimProblem> checkRoom(UUID newOwner, Claim claim) {
        if (ownedBy(newOwner).size() + pending(newOwner).count() >= maxClaims(newOwner)) {
            return Optional.of(ClaimProblem.TOO_MANY_CLAIMS);
        }
        return usesBalance(claim) && exceedsBalance(newOwner, claim.area().blocks()) ? Optional.of(ClaimProblem.OVER_BALANCE) : Optional.empty();
    }

    private Stream<Reservation> pending(UUID owner) {
        return reservations.stream().filter(r -> r.claim() == 0 && r.owner().equals(owner));
    }

    private boolean allowsWorld(UUID world) {
        String name = worldNames.apply(world);
        return name != null && settings.get().claims().allowsWorld(name);
    }

    private boolean isTooNarrow(ClaimArea area) {
        return Math.min(area.width(), area.length()) < settings.get().claims().minSide();
    }

    private boolean exceedsBalance(UUID owner, long additional) {
        return hasBalances() && spentBlocks(owner) + additional > balance(owner);
    }

    /** @param except id do terreno que pode ocupar a área, ou 0 */
    private boolean isFree(ClaimArea area, long except) {
        return index.overlapping(area).stream().allMatch(claim -> claim.id() == except)
                && reservations.stream().noneMatch(r -> r.area().overlaps(area) && (except == 0 || r.claim() != except));
    }

    public static boolean isValidName(String name) {
        return NAME.matcher(name).matches();
    }

    /** Se {@code owner} já usa o nome em um terreno diferente de {@code except}. */
    public boolean isNameTaken(UUID owner, String name, @Nullable Claim except) {
        return ownedBy(owner).stream()
                .anyMatch(claim -> (except == null || claim.id() != except.id()) && claim.name().equalsIgnoreCase(name))
                || pending(owner).anyMatch(r -> r.name().equalsIgnoreCase(name));
    }

    /** Primeiro nome livre na sequência "Terreno 1", "Terreno 2"... */
    public String suggestName(UUID owner) {
        int number = 1;
        while (isNameTaken(owner, Language.current().claimName(number), null)) {
            number++;
        }
        return Language.current().claimName(number);
    }

    /**
     * Cria um terreno. A área fica reservada enquanto o banco grava, então dois pedidos
     * simultâneos não conseguem o mesmo lugar.
     *
     * @throws IllegalArgumentException se {@link #check}, {@link #isValidName} ou
     *                                  {@link #isNameTaken} recusarem o pedido
     */
    public CompletableFuture<Claim> create(UUID owner, ClaimArea area, String name) {
        require(check(owner, area));
        requireFreeName(owner, name, null);
        Reservation reservation = new Reservation(0, owner, area, name);
        reservations.add(reservation);
        return repository.insert(owner, area, name).handleAsync((claim, error) -> {
            reservations.remove(reservation);
            rethrow(error);
            if (active) {
                index.put(claim);
            }
            return claim;
        }, mainThread);
    }

    /**
     * Quem chama já verificou com {@link #checkResize}, ou só com {@link #checkPlace} se for a
     * administração.
     */
    public CompletableFuture<Void> resize(Claim claim, ClaimArea area, UUID actor) {
        require(checkPlace(claim, area));
        Reservation reservation = new Reservation(claim.id(), claim.owner(), area, claim.name());
        reservations.add(reservation);
        return change(claim, () -> repository.updateArea(claim, area, actor), c -> c.withArea(area))
                .whenComplete((ignored, error) -> reservations.remove(reservation));
    }

    /** @throws IllegalArgumentException se {@link #checkTransfer} recusar o pedido */
    public CompletableFuture<Void> transfer(Claim claim, UUID newOwner, UUID actor) {
        require(checkTransfer(claim, newOwner));
        // Conta nos limites de quem recebe, para dois pedidos ao mesmo tempo não passarem deles.
        Reservation reservation = new Reservation(0, newOwner, claim.area(), claim.name());
        reservations.add(reservation);
        return change(claim, () -> repository.transfer(claim, newOwner, actor), c -> c.withOwner(newOwner))
                .whenComplete((ignored, error) -> reservations.remove(reservation));
    }

    /** A administração não segue os limites de quem recebe, e um nome repetido é trocado. */
    public CompletableFuture<Void> forceTransfer(Claim claim, UUID newOwner, UUID actor) {
        String name = isNameTaken(newOwner, claim.name(), claim) ? suggestName(newOwner) : claim.name();
        Claim renamed = claim.withName(name);
        Reservation reservation = new Reservation(0, newOwner, claim.area(), name);
        reservations.add(reservation);
        return change(claim, () -> repository.transfer(renamed, newOwner, actor), c -> c.withName(name).withOwner(newOwner))
                .whenComplete((ignored, error) -> reservations.remove(reservation));
    }

    /**
     * Passa o terreno a quem o comprou, sem os membros, as permissões e as listas do antigo dono. Um nome
     * repetido é trocado. Quem chama já verificou os limites de quem recebe.
     *
     * @param alongside gravado junto com a troca de dono, por inteiro ou nada
     */
    public <T> CompletableFuture<T> sell(Claim claim, UUID newOwner, UUID actor, SqlWork<T> alongside) {
        String name = isNameTaken(newOwner, claim.name(), claim) ? suggestName(newOwner) : claim.name();
        Reservation reservation = new Reservation(0, newOwner, claim.area(), name);
        reservations.add(reservation);
        return this.<T>change(claim, () -> repository.sell(claim.withName(name), newOwner, actor, alongside),
                (current, ignored) -> current.soldTo(newOwner, name))
                .whenComplete((ignored, error) -> reservations.remove(reservation));
    }

    /** @param enabled {@code null} volta ao padrão do servidor */
    public CompletableFuture<Void> setFlag(Claim claim, ClaimFlag flag, @Nullable Boolean enabled, UUID actor) {
        return change(claim, () -> repository.updateFlag(claim.id(), flag, enabled, actor), c -> c.withFlag(flag, enabled));
    }

    /** Soma uma compra aos limites do terreno. */
    public CompletableFuture<Void> addExtras(Claim claim, Extras bought, UUID actor) {
        Extras total = claim.extras().plus(bought);
        return change(claim, () -> repository.updateExtras(claim.id(), total, actor), c -> c.withExtras(total));
    }

    /** Aumenta quantos terrenos o jogador pode ter. */
    public CompletableFuture<Void> addClaims(UUID owner, int amount) {
        return repository.addExtraClaims(owner, amount)
                .thenAcceptAsync(total -> extraClaims.put(owner, total), mainThread);
    }

    /** @param color {@code null} volta à cor comum */
    public CompletableFuture<Void> paint(Claim claim, @Nullable String color, UUID actor) {
        return change(claim, () -> repository.updateColor(claim.id(), color, actor), c -> c.withColor(color));
    }

    public CompletableFuture<Void> levelUp(Claim claim, UUID actor) {
        int level = claim.level() + 1;
        return change(claim, () -> repository.updateLevel(claim.id(), level, actor), c -> c.withLevel(level));
    }

    /** Apaga o terreno de vez. */
    public CompletableFuture<Void> delete(Claim claim, UUID actor) {
        return save(claim, () -> repository.delete(claim, actor), ignored -> index.remove(claim.id()));
    }

    /** Libera a área e guarda os dados, para {@link #restore} poder trazer o terreno de volta. */
    public CompletableFuture<Void> abandon(Claim claim, UUID actor) {
        return save(claim, () -> repository.abandon(claim, actor), ignored -> index.remove(claim.id()));
    }

    public CompletableFuture<List<Claim>> abandoned() {
        return repository.loadAbandoned().thenApplyAsync(Function.identity(), mainThread);
    }

    /**
     * Traz de volta um terreno abandonado. Só a área precisa estar livre: a administração pode
     * passar por cima dos limites do proprietário.
     *
     * @return falso se a área já tem outro terreno
     */
    public CompletableFuture<Boolean> restore(Claim claim, UUID actor) {
        if (!isFree(claim.area(), 0)) {
            return CompletableFuture.completedFuture(false);
        }
        Claim restored = isNameTaken(claim.owner(), claim.name(), claim)
                ? claim.withName(suggestName(claim.owner()))
                : claim;
        Reservation reservation = new Reservation(claim.id(), claim.owner(), claim.area(), restored.name());
        reservations.add(reservation);
        return save(claim, () -> repository.restore(restored, actor), ignored -> index.put(restored))
                .whenComplete((ignored, error) -> reservations.remove(reservation))
                .thenApply(ignored -> true);
    }

    /** Apaga de vez os terrenos abandonados há mais tempo do que o configurado. */
    CompletableFuture<Integer> purgeAbandoned() {
        return repository.purgeAbandoned(Instant.now().minus(settings.get().claims().keepAbandoned()));
    }

    public CompletableFuture<Void> rename(Claim claim, String name, UUID actor) {
        requireFreeName(claim.owner(), name, claim);
        return change(claim, () -> repository.updateName(claim.id(), name, actor), c -> c.withName(name));
    }

    public CompletableFuture<Void> describe(Claim claim, String description, UUID actor) {
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Descrição longa demais");
        }
        return change(claim, () -> repository.updateDescription(claim.id(), description, actor),
                c -> c.withDescription(description));
    }

    /**
     * Altera um terreno: grava com {@code saving} e só então aplica {@code change} à versão que
     * está no índice. Um terreno aceita uma alteração por vez, então o que foi verificado antes de
     * chamar este método continua valendo quando a gravação termina.
     *
     * @return falha com {@link BusyException} se outra alteração ainda não terminou
     */
    public CompletableFuture<Void> change(Claim claim, Supplier<CompletableFuture<Void>> saving,
                                          UnaryOperator<Claim> change) {
        return change(claim, saving, (current, ignored) -> change.apply(current));
    }

    /** Como o outro, para quando a alteração depende do que o banco devolveu. */
    public <T> CompletableFuture<T> change(Claim claim, Supplier<CompletableFuture<T>> saving,
                                           BiFunction<Claim, T, Claim> change) {
        return save(claim, saving,
                saved -> index.byId(claim.id()).map(c -> change.apply(c, saved)).ifPresent(index::put));
    }

    private <T> CompletableFuture<T> save(Claim claim, Supplier<CompletableFuture<T>> saving, Consumer<T> whenSaved) {
        if (!changing.add(claim.id())) {
            return CompletableFuture.failedFuture(new BusyException());
        }
        return saving.get().handleAsync((saved, error) -> {
            changing.remove(claim.id());
            rethrow(error);
            if (active) {
                whenSaved.accept(saved);
            }
            return saved;
        }, mainThread);
    }

    private static void require(Optional<ClaimProblem> problem) {
        if (problem.isPresent()) {
            throw new IllegalArgumentException("Pedido recusado: " + problem.get());
        }
    }

    private void requireFreeName(UUID owner, String name, @Nullable Claim except) {
        if (!isValidName(name) || isNameTaken(owner, name, except)) {
            throw new IllegalArgumentException("Nome recusado: " + name);
        }
    }

    private static void rethrow(@Nullable Throwable error) {
        if (error != null) {
            throw error instanceof CompletionException wrapped ? wrapped : new CompletionException(error);
        }
    }
}
