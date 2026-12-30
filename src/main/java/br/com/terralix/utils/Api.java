package br.com.terralix.utils;

/** O que a API deste servidor tem. Cada versão do jogo trouxe algo, e o plugin roda desde a 1.8. */
public final class Api {

    /** A 1.13 deu um nome a cada bloco e item. Antes, as variações eram um número: a lã preta era {@code WOOL:15}. */
    public static final boolean FLATTENED = has("org.bukkit.block.data.BlockData");

    private Api() {
    }

    public static boolean has(String type) {
        try {
            Class.forName(type, false, Api.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** O tipo e os argumentos precisam existir em todas as versões. */
    public static boolean has(Class<?> type, String method, Class<?>... arguments) {
        try {
            type.getMethod(method, arguments);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }
}
