package br.com.terralix.realestate;

import br.com.terralix.utils.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Um terreno que ainda está sendo pago. Ele já é do comprador, mas volta para quem vendeu se as parcelas
 * ficarem em atraso por tempo demais.
 *
 * @param tax  o imposto de cada parcela, em porcentagem, combinado no dia da venda
 * @param late há quanto tempo está em atraso, sem contar o servidor desligado
 */
public record Financing(long id, long sale, long claim, UUID seller, UUID buyer, boolean official, double installment,
                        int installments, int paid, int days, Instant dueAt, Duration late, int tax) {

    Financing withId(long newId) {
        return new Financing(newId, sale, claim, seller, buyer, official, installment, installments, paid, days, dueAt, late, tax);
    }

    public int remaining() {
        return installments - paid;
    }

    /** Quanto falta para o terreno ficar livre. */
    public double debt() {
        return Money.cents(installment * remaining());
    }

    public boolean isLate() {
        return !late.isZero();
    }

    /** Depois de um tempo com o servidor desligado, os vencimentos que passaram não são cobrados de uma vez. */
    Financing afterPaying(int count, Instant now) {
        Instant next = dueAt.plus(Duration.ofDays((long) days * count));
        return new Financing(id, sale, claim, seller, buyer, official, installment, installments, paid + count, days,
                next.isBefore(now) ? now.plus(Duration.ofDays(days)) : next, Duration.ZERO, tax);
    }

    Financing withLate(Duration newLate) {
        return new Financing(id, sale, claim, seller, buyer, official, installment, installments, paid, days, dueAt, newLate, tax);
    }
}
