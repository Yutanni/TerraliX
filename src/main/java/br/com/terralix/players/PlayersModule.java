package br.com.terralix.players;

import br.com.terralix.core.Module;

/** Lê as preferências de quem entra. Os outros módulos dependem dele, então está sempre ligado. */
public final class PlayersModule implements Module {

    public static final String ID = "jogadores";

    private final PlayerSettings settings;

    public PlayersModule(PlayerSettings settings) {
        this.settings = settings;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void enable() {
        settings.start();
    }

    @Override
    public void disable() {
        settings.stop();
    }
}
