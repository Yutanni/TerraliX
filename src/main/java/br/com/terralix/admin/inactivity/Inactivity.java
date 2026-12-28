package br.com.terralix.admin.inactivity;

import br.com.terralix.claims.Claim;
import java.time.Instant;

/** Um terreno parado e em que ponto do aviso ele está. */
public record Inactivity(Claim claim, Stage stage, Instant lastActivity, Instant changedAt) {

    /** Os nomes vão para o banco. */
    public enum Stage {
        FIRST_WARNING("primeiro-aviso"),
        SECOND_WARNING("segundo-aviso"),
        /** Esperando a administração decidir. */
        REVIEW("revisao"),
        /** A administração decidiu manter o terreno; o prazo recomeça. */
        KEPT("mantido");

        private final String id;

        Stage(String id) {
            this.id = id;
        }

        /** Nome usado nas mensagens. */
        public String id() {
            return id;
        }
    }
}
