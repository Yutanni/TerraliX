package br.com.terralix.claims;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.jspecify.annotations.Nullable;

/** Cores que um dono pode dar aos limites do terreno. */
public enum ClaimColor {

    BRANCO(DyeColor.WHITE, Material.WHITE_CONCRETE),
    LARANJA(DyeColor.ORANGE, Material.ORANGE_CONCRETE),
    MAGENTA(DyeColor.MAGENTA, Material.MAGENTA_CONCRETE),
    AZUL_CLARO(DyeColor.LIGHT_BLUE, Material.LIGHT_BLUE_CONCRETE),
    AMARELO(DyeColor.YELLOW, Material.YELLOW_CONCRETE),
    VERDE_LIMAO(DyeColor.LIME, Material.LIME_CONCRETE),
    ROSA(DyeColor.PINK, Material.PINK_CONCRETE),
    CINZA(DyeColor.GRAY, Material.GRAY_CONCRETE),
    CIANO(DyeColor.CYAN, Material.CYAN_CONCRETE),
    ROXO(DyeColor.PURPLE, Material.PURPLE_CONCRETE),
    AZUL(DyeColor.BLUE, Material.BLUE_CONCRETE),
    MARROM(DyeColor.BROWN, Material.BROWN_CONCRETE),
    VERDE(DyeColor.GREEN, Material.GREEN_CONCRETE),
    VERMELHO(DyeColor.RED, Material.RED_CONCRETE),
    PRETO(DyeColor.BLACK, Material.BLACK_CONCRETE);

    private final DyeColor dye;
    private final Material block;

    ClaimColor(DyeColor dye, Material block) {
        this.dye = dye;
        this.block = block;
    }

    /** Nome no banco e nos comandos, como {@code azul-claro}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public Color glow() {
        return dye.getColor();
    }

    public Material block() {
        return block;
    }

    public static Optional<ClaimColor> byId(@Nullable String id) {
        return Arrays.stream(values()).filter(color -> color.id().equalsIgnoreCase(id)).findFirst();
    }
}
