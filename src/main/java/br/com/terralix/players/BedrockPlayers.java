package br.com.terralix.players;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Reconhece quem joga pelo celular ou console, através do Geyser. Essas pessoas não clicam em textos do chat, só têm um
 * tipo de clique nos menus e não veem entidades de exibição.
 */
public final class BedrockPlayers {

    /** O Geyser e o Floodgate são opcionais, então são procurados pelo nome. */
    private static final Predicate<UUID> FLOODGATE =
            find("org.geysermc.floodgate.api.FloodgateApi", "getInstance", "isFloodgatePlayer");
    private static final Predicate<UUID> GEYSER = find("org.geysermc.geyser.api.GeyserApi", "api", "isBedrockPlayer");

    private BedrockPlayers() {
    }

    /** Uma conta ligada a uma do Java usa o UUID do Java, e só o Floodgate ou o Geyser sabem dela. */
    public static boolean isBedrock(UUID player) {
        // O Floodgate dá UUIDs que começam com zeros, o que nenhuma conta do Java tem.
        return player.getMostSignificantBits() == 0 || FLOODGATE.test(player) || GEYSER.test(player);
    }

    private static Predicate<UUID> find(String type, String instance, String question) {
        try {
            Class<?> api = Class.forName(type, false, BedrockPlayers.class.getClassLoader());
            Method getter = api.getMethod(instance);
            Method check = api.getMethod(question, UUID.class);
            return player -> ask(getter, check, player);
        } catch (ReflectiveOperationException | LinkageError e) {
            return player -> false;
        }
    }

    private static boolean ask(Method getter, Method check, UUID player) {
        try {
            @Nullable Object api = getter.invoke(null);
            return api != null && Boolean.TRUE.equals(check.invoke(api, player));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
