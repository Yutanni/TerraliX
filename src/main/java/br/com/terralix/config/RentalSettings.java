package br.com.terralix.config;

import java.time.Duration;

/**
 * A seção {@code aluguel} do config.yml.
 *
 * @param maxAhead            quantas cobranças um inquilino pode ter pagas ao mesmo tempo, contando a atual
 * @param warning             quanto antes de um vencimento o inquilino é avisado
 * @param maxPayments         quantas cobranças um contrato pode combinar
 * @param openEnded           se um contrato pode ser por tempo indeterminado
 * @param maxDeposit          a maior caução, em aluguéis
 * @param proposalTime        quanto tempo uma proposta espera resposta
 * @param retry               de quanto em quanto tempo o plugin tenta cobrar quem está atrasado
 * @param grace               quanto tempo de atraso começa a inadimplência
 * @param tolerance           quanto tempo de atraso encerra o contrato
 * @param finePercent         a multa da inadimplência, em porcentagem do aluguel
 * @param suspendConstruction se quem está inadimplente deixa de construir e quebrar
 * @param terminate           se o atraso encerra o contrato
 * @param withdrawal          quanto tempo o inquilino tem para retirar os itens no fim
 */
public record RentalSettings(double maxPrice, Duration minPeriod, Duration maxPeriod, int maxPerPlayer, int maxAhead,
                             Duration warning, int maxPayments, boolean openEnded, int maxDeposit, Duration proposalTime,
                             Duration retry, Duration grace, Duration tolerance, int finePercent,
                             boolean suspendConstruction, boolean terminate, Duration withdrawal) {

    static RentalSettings from(YamlReader read) {
        return new RentalSettings(read.money("aluguel.preco-maximo"),
                hours(read, "prazo-minimo-horas", 1, 8_760),
                Duration.ofDays(read.integer("aluguel.prazo-maximo-dias", 1, 3_650)),
                read.integer("aluguel.por-jogador", 1, 1_000),
                read.integer("aluguel.periodos-adiantados", 1, 100),
                hours(read, "avisar-horas-antes", 0, 720),
                read.integer("aluguel.cobrancas-maximo", 1, 1_000),
                read.bool("aluguel.tempo-indeterminado"),
                read.integer("aluguel.caucao-maxima", 0, 100),
                hours(read, "proposta-expira-horas", 1, 720),
                hours(read, "atraso.tentar-a-cada-horas", 1, 24),
                hours(read, "atraso.inadimplencia-horas", 1, 720),
                hours(read, "atraso.encerrar-horas", 1, 2_160),
                read.integer("aluguel.atraso.multa-porcento", 0, 100),
                read.bool("aluguel.atraso.suspender-construcao"),
                read.bool("aluguel.atraso.encerrar"),
                hours(read, "retirada-horas", 0, 2_160));
    }

    private static Duration hours(YamlReader read, String key, int min, int max) {
        return Duration.ofHours(read.integer("aluguel." + key, min, max));
    }
}
