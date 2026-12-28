package br.com.terralix.realestate;

import br.com.terralix.utils.Money;

/**
 * As condições de uma venda em parcelas.
 *
 * @param down     a entrada, em porcentagem do preço
 * @param days     o intervalo entre as parcelas
 * @param interest os juros sobre o que não foi pago na entrada, em porcentagem
 */
public record Plan(int down, int installments, int days, int interest) {

    public double downPayment(double price) {
        return Money.percent(price, down);
    }

    public double installment(double price) {
        return Math.max(0.01, Money.cents((price - downPayment(price)) * (100 + interest) / 100 / installments));
    }

    /** Tudo o que o comprador paga no fim. */
    public double total(double price) {
        return Money.cents(downPayment(price) + installment(price) * installments);
    }
}
