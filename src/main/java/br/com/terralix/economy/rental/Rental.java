package br.com.terralix.economy.rental;

import br.com.terralix.permissions.ClaimAction;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Um contrato ou uma proposta. Imutável.
 *
 * @param createdAt quando foi proposto ou, depois de aceito, quando começou
 * @param guests    quem o inquilino autorizou e até quando, ou {@link #FOREVER}
 */
public record Rental(long id, long claim, long subdivision, UUID tenant, RentalTerms terms, Instant createdAt,
                     State state, Map<UUID, Instant> guests) {

    /** Uma autorização que vale até o fim do contrato. */
    public static final Instant FOREVER = Instant.MAX;

    /** O que o inquilino faz enquanto retira os itens dele. */
    private static final Set<ClaimAction> WITHDRAWAL = Set.of(ClaimAction.CONTAINER, ClaimAction.FURNACE,
            ClaimAction.DOOR, ClaimAction.ANIMAL, ClaimAction.VEHICLE);
    private static final Set<ClaimAction> CONSTRUCTION = Set.of(ClaimAction.BUILD, ClaimAction.BREAK);

    /**
     * O que muda durante o contrato.
     *
     * @param paidUntil o próximo vencimento
     * @param endsAt    quando o contrato acaba, ou {@code null} se for por tempo indeterminado
     * @param deposit   quanto da caução o plugin ainda guarda
     * @param clock     há quanto tempo está em atraso ou em encerramento, sem contar o servidor desligado
     * @param autoRenew se o inquilino quer continuar depois de {@code endsAt}
     * @param renewable se o dono aceita continuar depois do que foi combinado
     * @param outcome   como termina um contrato em encerramento
     */
    public record State(RentalStatus status, Instant paidUntil, @Nullable Instant endsAt, double deposit, double fine,
                        Duration clock, boolean autoRenew, boolean renewable, @Nullable RentalStatus outcome) {
    }

    public Rental {
        guests = Map.copyOf(guests);
    }

    /** Um contrato que começa agora, já com a primeira cobrança paga. */
    static Rental start(long claim, long subdivision, UUID tenant, RentalTerms terms, Instant now) {
        return new Rental(0, claim, subdivision, tenant, terms, now, new State(RentalStatus.ACTIVE, now.plus(terms.period()),
                terms.isOpenEnded() ? null : now.plus(terms.length()), terms.deposit(), 0, Duration.ZERO, false, true, null),
                Map.of());
    }

    static Rental proposal(long claim, long subdivision, UUID tenant, RentalTerms terms, Instant now) {
        return new Rental(0, claim, subdivision, tenant, terms, now, new State(RentalStatus.PENDING, now, null, 0, 0,
                Duration.ZERO, false, true, null), Map.of());
    }

    public RentalStatus status() {
        return state.status();
    }

    public double price() {
        return terms.price();
    }

    public Instant paidUntil() {
        return state.paidUntil();
    }

    /** Se o contrato segue sozinho depois do que já está pago ou combinado. */
    public boolean isAutomatic() {
        return state.endsAt() == null || state.autoRenew();
    }

    /** Se o próximo vencimento é o fim do contrato, e não mais uma cobrança. */
    public boolean endsNext() {
        boolean over = state.endsAt() != null && !state.paidUntil().isBefore(state.endsAt());
        return over && !(state.autoRenew() && state.renewable()) || state.endsAt() == null && !state.renewable();
    }

    /** O aluguel e, se houver, a multa. */
    public double due() {
        return price() + state.fine();
    }

    /** Quanto vale o tempo já pago que ainda não passou, em centavos inteiros. */
    double unused(Instant now) {
        return share(Duration.between(now, state.paidUntil()));
    }

    /** O tempo usado sem pagar e a multa. */
    double debt() {
        return state.status().isLate() ? share(state.clock()) + state.fine() : 0;
    }

    private double share(Duration time) {
        double exact = price() * Math.max(0, time.toMillis()) / terms.period().toMillis();
        return Math.floor(exact * 100 + 1e-6) / 100;
    }

    /** O que cada pessoa pode fazer no lugar agora. */
    Map<UUID, Set<ClaimAction>> access(boolean suspendConstruction) {
        if (status() == RentalStatus.CLOSING) {
            return Map.of(tenant, WITHDRAWAL);
        }
        Set<ClaimAction> allowed = status() == RentalStatus.DEFAULTED && suspendConstruction
                ? terms.withActions(CONSTRUCTION, false).actions() : terms.actions();
        Map<UUID, Set<ClaimAction>> access = new HashMap<>();
        guests.keySet().forEach(guest -> access.put(guest, allowed));
        access.put(tenant, allowed);
        return access;
    }

    Rental withId(long newId) {
        return new Rental(newId, claim, subdivision, tenant, terms, createdAt, state, guests);
    }

    Rental withTerms(RentalTerms newTerms) {
        return new Rental(id, claim, subdivision, tenant, newTerms, createdAt, state, guests);
    }

    Rental withGuest(UUID guest, @Nullable Instant until) {
        Map<UUID, Instant> changed = new HashMap<>(guests);
        if (until == null) {
            changed.remove(guest);
        } else {
            changed.put(guest, until);
        }
        return withGuests(changed);
    }

    Rental withGuests(Map<UUID, Instant> newGuests) {
        return new Rental(id, claim, subdivision, tenant, terms, createdAt, state, newGuests);
    }

    /** Mais uma cobrança paga. O vencimento segue a data original, mesmo para quem pagou atrasado. */
    Rental paid() {
        Instant next = state.paidUntil().plus(terms.period());
        Instant end = state.endsAt();
        if (end != null && next.isAfter(end)) {
            // Passou do combinado: a renovação automática vale por outro contrato igual, e a manual, por uma cobrança.
            end = state.autoRenew() ? end.plus(terms.length()) : next;
        }
        return with(new State(RentalStatus.ACTIVE, next, end, state.deposit(), 0, Duration.ZERO, state.autoRenew(),
                state.renewable(), null));
    }

    Rental late(RentalStatus status, double fine, Duration clock) {
        return with(new State(status, state.paidUntil(), state.endsAt(), state.deposit(), fine, clock, state.autoRenew(),
                state.renewable(), null));
    }

    /** A caução já foi acertada, e só falta retirar os itens. */
    Rental closing(RentalStatus outcome) {
        return with(new State(RentalStatus.CLOSING, state.paidUntil(), state.endsAt(), 0, 0, Duration.ZERO, false, false,
                outcome)).withGuests(Map.of());
    }

    Rental withClock(Duration clock) {
        return with(new State(state.status(), state.paidUntil(), state.endsAt(), state.deposit(), state.fine(), clock,
                state.autoRenew(), state.renewable(), state.outcome()));
    }

    /** Sem renovação, um contrato por tempo indeterminado acaba no próximo vencimento. */
    Rental withAutomatic(boolean automatic) {
        Instant end = !terms.isOpenEnded() ? state.endsAt() : automatic ? null : state.paidUntil();
        return with(new State(state.status(), state.paidUntil(), end, state.deposit(), state.fine(), state.clock(),
                automatic && !terms.isOpenEnded(), state.renewable(), state.outcome()));
    }

    Rental withRenewable(boolean renewable) {
        return with(new State(state.status(), state.paidUntil(), state.endsAt(), state.deposit(), state.fine(),
                state.clock(), state.autoRenew(), renewable, state.outcome()));
    }

    /** Desconta um tempo em que ninguém pôde usar o lugar, como dias de servidor desligado. */
    Rental postponed(Duration time) {
        Instant end = state.endsAt();
        return with(new State(state.status(), state.paidUntil().plus(time), end == null ? null : end.plus(time),
                state.deposit(), state.fine(), state.clock(), state.autoRenew(), state.renewable(), state.outcome()));
    }

    private Rental with(State newState) {
        return new Rental(id, claim, subdivision, tenant, terms, createdAt, newState, guests);
    }
}
