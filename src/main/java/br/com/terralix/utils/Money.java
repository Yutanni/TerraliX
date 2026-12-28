package br.com.terralix.utils;

/** Contas com dinheiro. */
public final class Money {

    private Money() {
    }

    /** Arredonda para centavos, para as partes de um valor sempre somarem o total. */
    public static double cents(double amount) {
        return Math.round(amount * 100) / 100.0;
    }

    public static double percent(double amount, double percent) {
        return cents(amount * percent / 100);
    }
}
