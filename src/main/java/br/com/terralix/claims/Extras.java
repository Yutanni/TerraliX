package br.com.terralix.claims;

/** O que foi comprado para um terreno e soma aos limites do nível dele. */
public record Extras(int area, int members, int subdivisions) {

    public static final Extras NONE = new Extras(0, 0, 0);

    public Extras plus(Extras other) {
        return new Extras(area + other.area, members + other.members, subdivisions + other.subdivisions);
    }
}
