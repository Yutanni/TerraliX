package br.com.terralix.config;

import java.time.Duration;

/**
 * A seção {@code registros} do config.yml.
 *
 * @param keep       por quanto tempo guardar mudanças de blocos; as ações da administração ficam para sempre
 * @param containers se abrir baús também é registrado
 * @param maxRollback quantos blocos um rollback pode mudar de uma vez
 */
public record LogSettings(Duration keep, boolean containers, int maxRollback, int blocksPerTick) {

    static LogSettings from(YamlReader read) {
        return new LogSettings(Duration.ofDays(read.integer("registros.guardar-dias", 1, 3_650)),
                read.bool("registros.baus"),
                read.integer("registros.rollback.maximo-de-blocos", 1, 1_000_000),
                read.integer("registros.rollback.blocos-por-tick", 1, 5_000));
    }
}
