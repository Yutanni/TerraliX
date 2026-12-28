package br.com.terralix.claims;

import java.util.Arrays;
import java.util.Optional;

/** O que pode ou não acontecer em um terreno, à escolha do dono. Os nomes vão para o banco: não os mude. */
public enum ClaimFlag {

    PVP("pvp"),
    MONSTERS("monstros"),
    ANIMALS("animais"),
    EXPLOSIONS("explosoes"),
    FIRE("fogo"),
    /** Endermen, withers e outras criaturas mudando blocos. */
    MOB_DAMAGE("criaturas"),
    GROWTH("plantas"),
    LEAVES("folhas"),
    ICE("gelo"),
    HUNGER("fome"),
    FALL_DAMAGE("queda"),
    /** Visitantes chegando com pérola do End ou fruta do coro. */
    PEARLS("perolas"),
    MAP("mapa");

    private final String id;

    ClaimFlag(String id) {
        this.id = id;
    }

    /** Nome nos comandos, no config.yml e nas mensagens. */
    public String id() {
        return id;
    }

    /** Se ligar a regra pode destruir o que está no terreno. Um lugar alugado fica fora do alcance dela. */
    public boolean isDestructive() {
        return this == EXPLOSIONS || this == FIRE || this == MOB_DAMAGE;
    }

    public static Optional<ClaimFlag> byId(String id) {
        return Arrays.stream(values()).filter(flag -> flag.id.equalsIgnoreCase(id)).findFirst();
    }
}
