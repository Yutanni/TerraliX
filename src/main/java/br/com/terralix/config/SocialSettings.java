package br.com.terralix.config;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.NavigableMap;

/**
 * Visitas, reputação, correio, portais e anúncios no config.yml.
 *
 * @param minStay       quanto tempo dentro do terreno conta como visita
 * @param requestExpiry quando um pedido de visita sem resposta deixa de valer
 * @param entry         o aviso para quem entra no terreno de outra pessoa
 * @param dailyLimit    quantos pontos de reputação alguém pode ganhar por dia; 0 tira o limite
 * @param titles        títulos por reputação mínima, em ordem crescente, no formato MiniMessage
 */
public record SocialSettings(Duration minStay, Duration requestExpiry, EntryNotice entry, Duration intrusionInterval,
                             int intrusionAttempts, int dailyLimit, NavigableMap<Integer, String> titles, int mailbox, Duration mailInterval,
                             Duration keepMail, int portalsPerClaim, double adPrice, Duration adInterval) {

    /**
     * @param title  se o nome do terreno e o do dono aparecem no meio da tela
     * @param repeat quem sai e volta antes deste tempo não é avisado de novo
     */
    public record EntryNotice(boolean title, boolean sound, Duration repeat) {
    }

    static SocialSettings from(YamlReader read) {
        return new SocialSettings(
                read.seconds("visitas.permanencia-minima-segundos", 1, 3_600),
                read.seconds("visitas.pedido-expira-segundos", 10, 3_600),
                new EntryNotice(read.bool("visitas.aviso-de-entrada.na-tela"), read.bool("visitas.aviso-de-entrada.som"),
                        read.seconds("visitas.aviso-de-entrada.repetir-depois-de-segundos", 0, 3_600)),
                read.seconds("visitas.alerta-de-invasao.intervalo-segundos", 1, 86_400),
                read.integer("visitas.alerta-de-invasao.tentativas", 1, 1_000),
                read.integer("reputacao.limite-diario", 0, 1_000_000),
                Collections.unmodifiableNavigableMap(read.numbered("reputacao.titulos")),
                read.integer("correio.maximo-de-mensagens", 1, 1_000),
                read.seconds("correio.intervalo-segundos", 0, 86_400),
                Duration.ofDays(read.integer("correio.guardar-dias", 1, 3_650)),
                read.integer("portais.por-terreno", 0, 100),
                read.money("anuncios.preco"),
                Duration.ofMinutes(read.integer("anuncios.intervalo-minutos", 0, 10_080)));
    }

    /** O título de quem tem {@code points} pontos. Vazio se ela não chega nem ao primeiro. */
    public String title(int points) {
        Map.Entry<Integer, String> title = titles.floorEntry(points);
        return title == null ? "" : title.getValue();
    }
}
