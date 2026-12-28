package br.com.terralix.permissions;

import java.util.Arrays;
import java.util.Optional;

/** O que alguém pode fazer em um terreno. Os nomes vão para o banco: não os mude. */
public enum ClaimAction {
    BUILD("construir"),
    BREAK("quebrar"),
    CONTAINER("baus"),
    FURNACE("fornalhas"),
    ANIMAL("animais"),
    DOOR("portas"),
    REDSTONE("redstone"),
    VEHICLE("veiculos"),
    HARVEST("colheita"),
    MECHANISM("mecanismos");

    private final String id;

    ClaimAction(String id) {
        this.id = id;
    }

    /** Nome usado nos comandos e nos arquivos de configuração. */
    public String id() {
        return id;
    }

    public static Optional<ClaimAction> byId(String id) {
        return Arrays.stream(values()).filter(action -> action.id.equalsIgnoreCase(id)).findFirst();
    }
}
