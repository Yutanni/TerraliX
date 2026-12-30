package br.com.terralix.claims;

import br.com.terralix.utils.Materials;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** Cores que um dono pode dar aos limites do terreno. */
public enum ClaimColor {

    BRANCO(DyeColor.WHITE),
    LARANJA(DyeColor.ORANGE),
    MAGENTA(DyeColor.MAGENTA),
    AZUL_CLARO(DyeColor.LIGHT_BLUE),
    AMARELO(DyeColor.YELLOW),
    VERDE_LIMAO(DyeColor.LIME),
    ROSA(DyeColor.PINK),
    CINZA(DyeColor.GRAY),
    CIANO(DyeColor.CYAN),
    ROXO(DyeColor.PURPLE),
    AZUL(DyeColor.BLUE),
    MARROM(DyeColor.BROWN),
    VERDE(DyeColor.GREEN),
    VERMELHO(DyeColor.RED),
    PRETO(DyeColor.BLACK);

    private final DyeColor dye;

    ClaimColor(DyeColor dye) {
        this.dye = dye;
    }

    /** Nome no banco e nos comandos, como {@code azul-claro}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public Color glow() {
        return dye.getColor();
    }

    public ItemStack block() {
        return Objects.requireNonNull(Materials.item(dye.name() + "_CONCRETE"));
    }

    public static Optional<ClaimColor> byId(@Nullable String id) {
        return Arrays.stream(values()).filter(color -> color.id().equalsIgnoreCase(id)).findFirst();
    }
}
