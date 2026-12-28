package br.com.terralix.claims.subdivision;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.claims.subdivision.Subdivision.Box;
import br.com.terralix.config.Settings;
import br.com.terralix.permissions.PermissionRules;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** Regras das subdivisões: ficam dentro do terreno e não se sobrepõem. */
public final class SubdivisionService {

    public enum Problem { OUTSIDE, OVERLAPS, TOO_MANY, INVALID_NAME, NAME_TAKEN }

    private final ClaimService claims;
    private final SubdivisionRepository repository;
    private final Supplier<Settings> settings;

    public SubdivisionService(ClaimService claims, SubdivisionRepository repository, Supplier<Settings> settings) {
        this.claims = claims;
        this.repository = repository;
        this.settings = settings;
    }

    /** Verifica o que não depende da área: a quantidade e o nome. */
    public Optional<Problem> check(Claim claim, String name) {
        if (claim.subdivisions().size() >= settings.get().limits(claim).maxSubdivisions()) {
            return Optional.of(Problem.TOO_MANY);
        }
        return checkName(claim, name, null);
    }

    public Optional<Problem> checkName(Claim claim, String name, @Nullable Subdivision except) {
        if (!ClaimService.isValidName(name)) {
            return Optional.of(Problem.INVALID_NAME);
        }
        boolean taken = claim.subdivisions().stream()
                .anyMatch(s -> (except == null || s.id() != except.id()) && s.name().equalsIgnoreCase(name));
        return taken ? Optional.of(Problem.NAME_TAKEN) : Optional.empty();
    }

    /**
     * A região sobre {@code area} com toda a altura livre em volta de {@code y}: ela para na
     * subdivisão de baixo e na de cima. Assim, cada andar pode ser marcado do mesmo jeito.
     */
    public static Box fit(Claim claim, ClaimArea area, int y) {
        Box box = new Box(area.minX(), Box.BOTTOM, area.minZ(), area.maxX(), Box.TOP, area.maxZ());
        int minY = Box.BOTTOM;
        int maxY = Box.TOP;
        for (Subdivision other : claim.subdivisions()) {
            if (other.box().sharesColumn(box)) {
                if (other.box().maxY() < y) {
                    minY = Math.max(minY, other.box().maxY() + 1);
                } else if (other.box().minY() > y) {
                    maxY = Math.min(maxY, other.box().minY() - 1);
                }
            }
        }
        return box.withHeight(minY, maxY);
    }

    public Optional<Problem> checkBox(Claim claim, Box box, @Nullable Subdivision except) {
        if (!box.isInside(claim.area())) {
            return Optional.of(Problem.OUTSIDE);
        }
        boolean overlaps = claim.subdivisions().stream()
                .anyMatch(s -> (except == null || s.id() != except.id()) && s.box().overlaps(box));
        return overlaps ? Optional.of(Problem.OVERLAPS) : Optional.empty();
    }

    /** @throws IllegalArgumentException se {@link #check} ou {@link #checkBox} recusarem o pedido */
    public CompletableFuture<Subdivision> create(Claim claim, String name, Box box, UUID actor) {
        require(check(claim, name));
        require(checkBox(claim, box, null));
        return claims.<Long>change(claim, () -> repository.insert(claim.id(), name, box, actor),
                        (current, id) -> current.withSubdivision(created(id, name, box)))
                .thenApply(id -> created(id, name, box));
    }

    public CompletableFuture<Void> delete(Claim claim, Subdivision subdivision, UUID actor) {
        return claims.change(claim, () -> repository.delete(claim.id(), subdivision, actor),
                c -> c.withoutSubdivision(subdivision.id()));
    }

    /** @throws IllegalArgumentException se {@link #checkName} recusar o pedido */
    public CompletableFuture<Void> rename(Claim claim, Subdivision subdivision, String name, UUID actor) {
        require(checkName(claim, name, subdivision));
        return claims.change(claim, () -> repository.rename(claim.id(), subdivision, name, actor),
                c -> c.withSubdivision(subdivision.id(), s -> s.withName(name)));
    }

    /** @throws IllegalArgumentException se {@link #checkBox} recusar a nova altura */
    public CompletableFuture<Void> setHeight(Claim claim, Subdivision subdivision, int minY, int maxY, UUID actor) {
        Box box = subdivision.box().withHeight(minY, maxY);
        require(checkBox(claim, box, subdivision));
        return claims.change(claim, () -> repository.setHeight(claim.id(), subdivision, minY, maxY, actor),
                c -> c.withSubdivision(subdivision.id(), s -> s.withBox(box)));
    }

    public CompletableFuture<Void> setRestricted(Claim claim, Subdivision subdivision, boolean restricted, UUID actor) {
        return claims.change(claim, () -> repository.setRestricted(claim.id(), subdivision, restricted, actor),
                c -> c.withSubdivision(subdivision.id(), s -> s.withRestricted(restricted)));
    }

    private static Subdivision created(long id, String name, Box box) {
        return new Subdivision(id, name, box, false, false, PermissionRules.NONE);
    }

    private static void require(Optional<Problem> problem) {
        if (problem.isPresent()) {
            throw new IllegalArgumentException("Pedido recusado: " + problem.get());
        }
    }
}
