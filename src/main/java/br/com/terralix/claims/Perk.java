package br.com.terralix.claims;

import java.util.Arrays;
import java.util.Optional;

/** O que um nível de terreno pode liberar além de espaço. */
public enum Perk {

    WELCOME("boas-vindas"),
    COLOR("cor"),
    PORTAL("portal"),
    ADVERTISEMENT("anuncio"),
    FLIGHT("voar");

    private final String id;

    Perk(String id) {
        this.id = id;
    }

    /** Nome usado em {@code niveis} no config.yml e nas mensagens. */
    public String id() {
        return id;
    }

    public static Optional<Perk> byId(String id) {
        return Arrays.stream(values()).filter(perk -> perk.id.equalsIgnoreCase(id)).findFirst();
    }
}
