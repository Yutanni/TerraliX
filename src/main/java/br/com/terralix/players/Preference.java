package br.com.terralix.players;

import java.util.Locale;
import java.util.Optional;

/** Escolhas de cada jogador, gravadas em {@code player_settings}. */
public enum Preference {

    TELEPORT_REQUESTS("pedidos-de-teleporte"),
    MAIL("correio"),
    ENTRY_NOTICE("aviso-ao-entrar"),
    INTRUSION_ALERT("alerta-de-invasao"),
    VISIT_NOTICE("aviso-de-visita"),
    ADVERTISING("anuncios");

    private final String id;

    Preference(String id) {
        this.id = id;
    }

    /** Nome no banco, no comando e nas mensagens. Todas começam ligadas. */
    public String id() {
        return id;
    }

    public static Optional<Preference> byId(String id) {
        for (Preference preference : values()) {
            if (preference.id.equals(id.toLowerCase(Locale.ROOT))) {
                return Optional.of(preference);
            }
        }
        return Optional.empty();
    }
}
