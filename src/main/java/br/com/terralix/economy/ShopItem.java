package br.com.terralix.economy;

import br.com.terralix.claims.Extras;
import java.util.Arrays;
import java.util.Optional;

/** O que a loja vende. Tudo soma aos limites, do terreno ou de quem compra. */
public enum ShopItem {

    AREA("area"),
    MEMBERS("membros"),
    SUBDIVISIONS("subterrenos"),
    CLAIMS("terrenos"),
    BLOCKS("blocos");

    private final String id;

    ShopItem(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<ShopItem> byId(String id) {
        return Arrays.stream(values()).filter(item -> item.id.equalsIgnoreCase(id)).findFirst();
    }

    /** Se vale para o jogador, e não para um terreno. */
    public boolean isPersonal() {
        return this == CLAIMS || this == BLOCKS;
    }

    /** Quanto deste item já foi comprado para um terreno. */
    public int bought(Extras extras) {
        return switch (this) {
            case AREA -> extras.area();
            case MEMBERS -> extras.members();
            case SUBDIVISIONS -> extras.subdivisions();
            case CLAIMS, BLOCKS -> throw new IllegalArgumentException("É do jogador: " + this);
        };
    }

    public Extras extras(int amount) {
        return switch (this) {
            case AREA -> new Extras(amount, 0, 0);
            case MEMBERS -> new Extras(0, amount, 0);
            case SUBDIVISIONS -> new Extras(0, 0, amount);
            case CLAIMS, BLOCKS -> throw new IllegalArgumentException("É do jogador: " + this);
        };
    }
}
