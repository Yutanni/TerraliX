package br.com.terralix.platform;

/** Escolhe a plataforma pelo que o servidor oferece, não pelo nome dele: há outros feitos a partir do Paper. */
final class Platforms {

    /** Os testes usam para rodar tudo do jeito do Spigot. */
    static final String FORCE_SPIGOT = "terralix.spigot";

    private static final String PAPER_API = "io.papermc.paper.event.player.AsyncChatEvent";
    private static final String PAPER_PLATFORM = "br.com.terralix.platform.paper.PaperPlatform";

    private static final Platform CURRENT = choose();

    private Platforms() {
    }

    static Platform current() {
        return CURRENT;
    }

    private static Platform choose() {
        if (Boolean.getBoolean(FORCE_SPIGOT) || !exists(PAPER_API)) {
            return new SpigotPlatform();
        }
        try {
            return (Platform) Class.forName(PAPER_PLATFORM).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O .jar do TerraliX está incompleto", e);
        }
    }

    private static boolean exists(String type) {
        try {
            Class.forName(type, false, Platforms.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
