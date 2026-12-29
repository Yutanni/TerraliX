package br.com.terralix.economy.rental;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimService;
import br.com.terralix.config.RentalSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Durations;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * O que acontece com os contratos sem ninguém pedir: avisos, cobranças, atraso, encerramento e o fim
 * da retirada dos itens. Cada revisão dá no máximo um passo em cada contrato.
 */
final class RentalReview {

    static final Duration INTERVAL = Duration.ofMinutes(1);

    private final Context context;
    private final Payments payments;
    private final MailService mail;
    private final RentalService service;
    private final RentalLedger ledger;
    /** O vencimento sobre o qual cada inquilino já foi avisado, pelo id do contrato. */
    private final Map<Long, Instant> warned = new HashMap<>();
    /** Terrenos cuja revisão anterior ainda não terminou. */
    private final Set<Long> reviewing = new HashSet<>();

    RentalReview(Context context, Payments payments, MailService mail, RentalService service) {
        this.context = context;
        this.payments = payments;
        this.mail = mail;
        this.service = service;
        this.ledger = service.ledger();
    }

    void run() {
        service.payouts().deliver();
        Instant now = Instant.now();
        for (Rental proposal : ledger.proposals()) {
            if (!now.isBefore(service.expiresAt(proposal))) {
                context.logFailure(ledger.dropProposal(proposal).thenRun(() -> context.claims().byId(proposal.claim())
                        .ifPresent(claim -> mail.notify(claim.owner(), "aluguel.dono.sem-resposta",
                                unparsed("lugar", RentalService.describe(claim, proposal)),
                                unparsed("jogador", context.names().of(proposal.tenant()))))),
                        "Falha ao encerrar a proposta " + proposal.id() + ".");
            }
        }
        Map<Long, List<Rental>> byClaim = ledger.rentals().stream().collect(Collectors.groupingBy(Rental::claim));
        warned.keySet().retainAll(ledger.rentals().stream().map(Rental::id).collect(Collectors.toSet()));
        byClaim.forEach((claim, rentals) -> {
            if (!reviewing.add(claim)) {
                return;
            }
            // Um de cada vez, porque um terreno só aceita uma alteração por vez.
            CompletableFuture<Void> previous = CompletableFuture.completedFuture(null);
            for (Rental rental : rentals) {
                previous = previous.thenCompose(ignored -> review(rental.subdivision(), now));
            }
            context.logFailure(previous.whenComplete((ignored, error) -> reviewing.remove(claim)),
                    "Falha ao revisar os aluguéis do terreno " + claim + ".");
        });
    }

    void clear() {
        warned.clear();
        reviewing.clear();
    }

    /** Nunca falha: um contrato com problema não pode parar os outros. */
    private CompletableFuture<Void> review(long subdivision, Instant now) {
        Rental rental = ledger.rental(subdivision).orElse(null);
        Claim claim = rental == null ? null : context.claims().byId(rental.claim()).orElse(null);
        if (claim == null) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<?> step;
        try {
            step = step(claim, rental, now);
        } catch (RuntimeException e) {
            step = CompletableFuture.failedFuture(e);
        }
        return step.handle((ignored, error) -> {
            // Se outra alteração do terreno está sendo gravada, a próxima revisão tenta de novo.
            if (error != null && !ClaimService.isBusy(error)) {
                context.logger().log(Level.SEVERE, "Falha ao revisar o aluguel " + rental.id() + ".", error);
            }
            return null;
        });
    }

    private CompletableFuture<?> step(Claim claim, Rental rental, Instant now) {
        Map<UUID, Instant> guests = new HashMap<>(rental.guests());
        if (guests.values().removeIf(until -> !now.isBefore(until))) {
            return ledger.save(claim, rental.withGuests(guests), RentalLedger.Extra.NOTHING);
        }
        return switch (rental.status()) {
            case ACTIVE -> now.isBefore(rental.paidUntil()) ? warn(claim, rental, now) : due(claim, rental);
            case PAYMENT_DUE, DEFAULTED -> late(claim, rental);
            case CLOSING -> withdrawal(claim, rental);
            case PENDING, COMPLETED, CANCELLED -> CompletableFuture.completedFuture(null);
        };
    }

    private CompletableFuture<?> warn(Claim claim, Rental rental, Instant now) {
        Duration warning = settings().warning();
        if (!warning.isZero() && !rental.paidUntil().equals(warned.get(rental.id()))
                && now.plus(warning).isAfter(rental.paidUntil()) && rental.terms().period().compareTo(warning) > 0) {
            warned.put(rental.id(), rental.paidUntil());
            tell(rental.tenant(), rental.endsNext() ? "aluguel.inquilino.vai-acabar" : "aluguel.inquilino.vai-cobrar", claim,
                    rental, Duration.between(now, rental.paidUntil()));
        }
        return CompletableFuture.completedFuture(null);
    }

    /** Chegou um vencimento. */
    private CompletableFuture<?> due(Claim claim, Rental rental) {
        if (rental.endsNext()) {
            return service.close(claim, rental, RentalService.Ending.TERM, null);
        }
        if (!canCharge(rental)) {
            return CompletableFuture.completedFuture(null);
        }
        if (hasMoney(rental)) {
            return charge(claim, rental);
        }
        return ledger.save(claim, rental.late(RentalStatus.PAYMENT_DUE, 0, Duration.ZERO), RentalLedger.Extra.NOTHING)
                .thenAccept(late -> {
                    tell(late.tenant(), "aluguel.inquilino.pendente", claim, late, tolerance(late));
                    tell(claim.owner(), "aluguel.dono.pendente", claim, late, tolerance(late));
                });
    }

    private CompletableFuture<?> charge(Claim claim, Rental rental) {
        return service.pay(claim, rental).thenAccept(paid -> {
            tell(paid.tenant(), "aluguel.inquilino.cobrado", claim, rental, Duration.between(Instant.now(), paid.paidUntil()));
            tell(claim.owner(), "aluguel.dono.recebeu", claim, rental, Duration.ZERO);
        });
    }

    /** Um minuto a mais de atraso. */
    private CompletableFuture<?> late(Claim claim, Rental rental) {
        if (!canCharge(rental)) {
            return CompletableFuture.completedFuture(null);
        }
        RentalSettings settings = settings();
        Duration before = rental.state().clock();
        Duration clock = before.plus(INTERVAL);
        boolean over = settings.terminate() && clock.compareTo(tolerance(rental)) >= 0;
        boolean retry = clock.dividedBy(settings.retry()) > before.dividedBy(settings.retry());
        if ((over || retry) && hasMoney(rental)) {
            return charge(claim, rental);
        }
        Rental waited = rental.withClock(clock);
        if (over) {
            return service.close(claim, waited, RentalService.Ending.UNPAID, null);
        }
        if (rental.status() == RentalStatus.PAYMENT_DUE && clock.compareTo(settings.grace()) >= 0) {
            double fine = Math.round(rental.price() * settings.finePercent()) / 100.0;
            return ledger.save(claim, rental.late(RentalStatus.DEFAULTED, fine, clock), RentalLedger.Extra.NOTHING)
                    .thenAccept(defaulted -> {
                        Duration left = tolerance(defaulted).minus(clock);
                        tell(defaulted.tenant(), settings.suspendConstruction() ? "aluguel.inquilino.inadimplente-suspenso"
                                : "aluguel.inquilino.inadimplente", claim, defaulted, left);
                        tell(claim.owner(), "aluguel.dono.inadimplente", claim, defaulted, left);
                    });
        }
        return ledger.save(claim, waited, RentalLedger.Extra.NOTHING);
    }

    /** A tolerância nunca passa do intervalo entre cobranças, para a dívida não acumular. */
    private Duration tolerance(Rental rental) {
        Duration tolerance = settings().tolerance();
        Duration period = rental.terms().period();
        return tolerance.compareTo(period) < 0 ? tolerance : period;
    }

    private CompletableFuture<?> withdrawal(Claim claim, Rental rental) {
        if (context.server().getWorld(claim.area().world()) == null) {
            // Sem o mundo não há como guardar os itens.
            return CompletableFuture.completedFuture(null);
        }
        Duration total = settings().withdrawal();
        Duration before = rental.state().clock();
        Duration clock = before.plus(INTERVAL);
        if (clock.compareTo(total) >= 0) {
            return service.finish(claim, rental, null);
        }
        return ledger.save(claim, rental.withClock(clock), RentalLedger.Extra.NOTHING).thenAccept(saved -> {
            Duration reminder = total.minus(settings().warning());
            if (before.compareTo(reminder) < 0 && clock.compareTo(reminder) >= 0) {
                tell(saved.tenant(), "aluguel.inquilino.retirada-acabando", claim, saved, total.minus(clock));
            }
        });
    }

    /** O tempo sem economia não conta como atraso. */
    private boolean canCharge(Rental rental) {
        return rental.due() <= 0 || context.economy().isAvailable();
    }

    private boolean hasMoney(Rental rental) {
        return rental.due() <= 0 || context.economy().has(rental.tenant(), rental.due());
    }

    private void tell(UUID player, String key, Claim claim, Rental rental, Duration time) {
        mail.notify(player, key, unparsed("lugar", RentalService.describe(claim, rental)),
                unparsed("jogador", context.names().of(rental.tenant())),
                unparsed("preco", payments.format(rental.due())), unparsed("multa", payments.format(rental.state().fine())),
                unparsed("tempo", Durations.text(time)));
    }

    private RentalSettings settings() {
        return context.settings().get().rental();
    }
}
