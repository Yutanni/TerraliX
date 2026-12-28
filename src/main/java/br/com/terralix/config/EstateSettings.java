package br.com.terralix.config;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;

/**
 * A seção {@code imobiliaria} do config.yml.
 *
 * @param categories       os nomes das categorias, pelo id, na ordem do arquivo
 * @param viewpoints       quantos pontos uma visita guiada pode ter
 * @param saleTax          a parte de cada venda que sai de circulação, em porcentagem
 * @param visitTime        quanto tempo dura uma visita guiada
 */
public record EstateSettings(double maxPrice, int listingsPerPlayer, Map<String, String> categories, int viewpoints,
                             Duration proposalTime, int proposalsPerPlayer, int saleTax, Duration visitTime,
                             Featured featured, Auctions auctions, Financing financing, Appraisal appraisal,
                             PropertyTax propertyTax) {

    public record Featured(double price, Duration duration) {
    }

    /**
     * @param increment o menor aumento entre dois lances, em porcentagem do lance inicial
     * @param extension um lance dado com menos tempo do que isso estica o leilão
     */
    public record Auctions(Duration minimum, Duration maximum, int increment, Duration extension, boolean announce) {
    }

    /** @param tolerance quanto tempo de atraso devolve o terreno a quem vendeu */
    public record Financing(boolean enabled, int minDown, int maxInstallments, int maxInterest, Duration retry,
                            Duration tolerance) {
    }

    /**
     * @param spawnBonus  quanto vale a mais um terreno no spawn, em porcentagem; diminui até sumir em {@code spawnRadius}
     * @param salesRadius até onde outras vendas entram na conta
     */
    public record Appraisal(double perBlock, int spawnBonus, int spawnRadius, int salesRadius) {
    }

    /** @param exempt quantos blocos de cada jogador não pagam */
    public record PropertyTax(double perBlock, Duration interval, int exempt) {

        public boolean isEnabled() {
            return perBlock > 0;
        }
    }

    static EstateSettings from(YamlReader read) {
        String at = "imobiliaria.";
        return new EstateSettings(read.money(at + "preco-maximo"),
                read.integer(at + "anuncios-por-jogador", 1, 1_000),
                Collections.unmodifiableMap(read.named(at + "categorias")),
                read.integer(at + "pontos-de-vista", 0, 20),
                Duration.ofHours(read.integer(at + "proposta-expira-horas", 1, 720)),
                read.integer(at + "propostas-por-jogador", 1, 1_000),
                read.integer(at + "imposto-de-venda-porcento", 0, 90),
                read.seconds(at + "visita-segundos", 10, 3_600),
                new Featured(read.money(at + "destaque.preco"), Duration.ofDays(read.integer(at + "destaque.dias", 1, 365))),
                new Auctions(Duration.ofMinutes(read.integer(at + "leilao.duracao-minima-minutos", 1, 10_080)),
                        Duration.ofDays(read.integer(at + "leilao.duracao-maxima-dias", 1, 90)),
                        read.integer(at + "leilao.aumento-minimo-porcento", 1, 100),
                        read.seconds(at + "leilao.prorrogar-segundos", 0, 3_600), read.bool(at + "leilao.anunciar")),
                new Financing(read.bool(at + "parcelamento.ligado"),
                        read.integer(at + "parcelamento.entrada-minima-porcento", 1, 99),
                        read.integer(at + "parcelamento.parcelas-maximo", 1, 1_000),
                        read.integer(at + "parcelamento.juros-maximo-porcento", 0, 1_000),
                        Duration.ofHours(read.integer(at + "parcelamento.tentar-a-cada-horas", 1, 24)),
                        Duration.ofHours(read.integer(at + "parcelamento.tolerancia-horas", 1, 2_160))),
                new Appraisal(read.money(at + "avaliacao.preco-por-bloco"),
                        read.integer(at + "avaliacao.perto-do-spawn-porcento", 0, 1_000),
                        read.integer(at + "avaliacao.raio-do-spawn", 1, 10_000_000),
                        read.integer(at + "avaliacao.raio-das-vendas", 0, 10_000_000)),
                new PropertyTax(read.money(at + "imposto-de-propriedade.por-bloco"),
                        Duration.ofDays(read.integer(at + "imposto-de-propriedade.a-cada-dias", 1, 365)),
                        read.integer(at + "imposto-de-propriedade.isento-blocos", 0, 1_000_000_000)));
    }
}
