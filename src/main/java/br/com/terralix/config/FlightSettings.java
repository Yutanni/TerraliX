package br.com.terralix.config;

import br.com.terralix.permissions.ClaimRole;

/**
 * A seção {@code voo} do config.yml.
 *
 * @param role menor cargo que voa em um terreno
 */
public record FlightSettings(ClaimRole role) {

    static FlightSettings from(YamlReader read) {
        return new FlightSettings(read.role("voo.cargo-minimo"));
    }
}
