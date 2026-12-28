package br.com.terralix.economy.rental;

import br.com.terralix.permissions.ClaimAction;
import java.time.Duration;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * As condições de um aluguel. Um contrato guarda as do dia em que foi aceito.
 *
 * @param period   o intervalo entre as cobranças
 * @param payments quantas cobranças o contrato tem, ou {@link #OPEN_ENDED}
 * @param deposit  a caução, que o plugin guarda até o fim
 * @param actions  o que o inquilino pode fazer
 * @param sharing  se o inquilino pode autorizar outras pessoas
 * @param rules    o texto do dono, que o plugin não fiscaliza
 */
public record RentalTerms(double price, Duration period, int payments, double deposit, Set<ClaimAction> actions,
                          boolean sharing, String rules) {

    /** Por tempo indeterminado. */
    public static final int OPEN_ENDED = 0;

    /** O que vale enquanto o dono não escolhe nada. */
    static final RentalTerms DEFAULT = new RentalTerms(0, Duration.ofDays(7), OPEN_ENDED, 0,
            EnumSet.allOf(ClaimAction.class), true, "");

    public RentalTerms {
        actions = Set.copyOf(actions);
    }

    public boolean isOpenEnded() {
        return payments == OPEN_ENDED;
    }

    /** O que sai da conta do inquilino na hora de alugar. */
    public double upfront() {
        return price + deposit;
    }

    /** O contrato inteiro, ou uma cobrança se ele for por tempo indeterminado. */
    Duration length() {
        return period.multipliedBy(Math.max(1, payments));
    }

    public RentalTerms withPayment(double newPrice, Duration newPeriod, int newPayments, double newDeposit) {
        return new RentalTerms(newPrice, newPeriod, newPayments, newDeposit, actions, sharing, rules);
    }

    public RentalTerms withActions(Collection<ClaimAction> changed, boolean allowed) {
        Set<ClaimAction> all = EnumSet.noneOf(ClaimAction.class);
        all.addAll(actions);
        if (allowed) {
            all.addAll(changed);
        } else {
            changed.forEach(all::remove);
        }
        return new RentalTerms(price, period, payments, deposit, all, sharing, rules);
    }

    public RentalTerms withSharing(boolean newSharing) {
        return new RentalTerms(price, period, payments, deposit, actions, newSharing, rules);
    }

    public RentalTerms withRules(String newRules) {
        return new RentalTerms(price, period, payments, deposit, actions, sharing, newRules);
    }
}
