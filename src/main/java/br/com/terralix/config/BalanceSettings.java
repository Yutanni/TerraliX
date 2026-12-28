package br.com.terralix.config;

/**
 * A seção {@code saldo} do config.yml.
 *
 * @param initial       blocos que todos têm desde o começo
 * @param perHour       blocos por hora de jogo
 * @param maximumPlayed quanto se pode juntar só jogando
 */
public record BalanceSettings(int initial, int perHour, int maximumPlayed) {

    static BalanceSettings from(YamlReader read) {
        return new BalanceSettings(read.integer("saldo.inicial", 0, 1_000_000_000),
                read.integer("saldo.por-hora", 0, 1_000_000), read.integer("saldo.maximo-por-tempo", 0, 1_000_000_000));
    }
}
