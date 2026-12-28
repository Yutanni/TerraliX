package br.com.terralix.config;

import java.time.Duration;

/**
 * A seção {@code inatividade} do config.yml.
 *
 * @param members se a presença de um membro também mantém o terreno ativo
 */
public record InactivitySettings(Duration firstWarning, Duration secondWarning, Duration release, boolean members) {

    static InactivitySettings from(YamlReader read) {
        int first = read.integer("inatividade.primeiro-aviso-dias", 1, 3_650);
        int second = read.integer("inatividade.segundo-aviso-dias", 1, 3_650);
        int release = read.integer("inatividade.liberacao-dias", 1, 3_650);
        if (first >= second || second >= release) {
            read.problems().add("inatividade precisa ter os três prazos em ordem crescente");
        }
        return new InactivitySettings(Duration.ofDays(first), Duration.ofDays(second), Duration.ofDays(release),
                read.bool("inatividade.considerar-membros"));
    }
}
