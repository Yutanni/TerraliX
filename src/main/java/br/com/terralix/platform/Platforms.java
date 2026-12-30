package br.com.terralix.platform;

import br.com.terralix.utils.Api;

/** Escolhe a plataforma pelo que o servidor oferece, não pelo nome dele: há outros feitos a partir do Paper. */
final class Platforms {

    /** Os testes usam para rodar tudo do jeito do Spigot. */
    static final String FORCE_SPIGOT = "terralix.spigot";

    /** Existe no Paper 26. Um Paper mais antigo tem outros métodos, e nele o plugin usa a parte do Spigot, que é a mesma. */
    private static final String PAPER_API = "io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent";
    private static final String PAPER_PLATFORM = "br.com.terralix.platform.paper.PaperPlatform";

    private static final Platform CURRENT = choose();

    private Platforms() {
    }

    static Platform current() {
        return CURRENT;
    }

    private static Platform choose() {
        if (!Api.FLATTENED) {
            return new OldPlatform();
        }
        if (Boolean.getBoolean(FORCE_SPIGOT) || !Api.has(PAPER_API)) {
            return new SpigotPlatform();
        }
        try {
            return (Platform) Class.forName(PAPER_PLATFORM).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("O .jar do TerraliX está incompleto", e);
        }
    }
}
