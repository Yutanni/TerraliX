package br.com.terralix.social.visit;

/** Os números públicos de um terreno, usados pela central. */
public record ClaimStats(int visits, int visitors, int favorites, int ratings, int stars) {

    public static final ClaimStats NONE = new ClaimStats(0, 0, 0, 0, 0);

    /** A média das notas, de 1 a 5, ou 0 se ninguém avaliou. */
    public double average() {
        return ratings == 0 ? 0 : (double) stars / ratings;
    }
}
