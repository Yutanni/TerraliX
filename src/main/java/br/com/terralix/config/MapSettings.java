package br.com.terralix.config;

import java.time.Duration;

/**
 * A seção {@code mapa} do config.yml.
 *
 * @param closed  se os terrenos fechados a visitas também aparecem
 * @param members se os nomes dos membros aparecem, e não só quantos são
 */
public record MapSettings(Duration refresh, boolean closed, boolean members) {

    static MapSettings from(YamlReader read) {
        return new MapSettings(read.seconds("mapa.atualizar-segundos", 5, 3_600), read.bool("mapa.mostrar-fechados"),
                read.bool("mapa.mostrar-membros"));
    }
}
