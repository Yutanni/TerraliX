package br.com.terralix.realestate;

import br.com.terralix.utils.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Um leilão em andamento. Imutável: cada lance dá origem a outro estado.
 *
 * @param start     o lance inicial
 * @param increment o menor aumento entre dois lances
 * @param reserve   o menor preço que o dono aceita, ou 0
 * @param price     o lance que está ganhando, ou 0 se não houve nenhum
 * @param leader    quem deu esse lance
 * @param held      o lance máximo do líder, que o plugin guarda até o fim ou até alguém passar dele
 */
public record Auction(long id, long claim, UUID seller, double start, double increment, double reserve, double price,
                      @Nullable UUID leader, double held, Instant endsAt) {

    /** Um lance como aparece no histórico. */
    public record Bid(UUID player, double amount) {
    }

    /**
     * O que um lance muda.
     *
     * @param charge quanto cobrar de quem deu o lance
     * @param refund quanto devolver a quem estava ganhando
     */
    public record Result(Auction auction, double charge, double refund, List<Bid> bids) {
    }

    public static Auction open(long claim, UUID seller, double start, double increment, double reserve, Instant endsAt) {
        return new Auction(0, claim, seller, start, increment, reserve, 0, null, 0, endsAt);
    }

    Auction withId(long newId) {
        return new Auction(newId, claim, seller, start, increment, reserve, price, leader, held, endsAt);
    }

    public double minimumBid() {
        return leader == null ? start : Money.cents(price + increment);
    }

    public boolean isLedBy(UUID player) {
        return player.equals(leader);
    }

    /** Se o preço já chegou ao mínimo que o dono aceita. */
    public boolean reachesReserve() {
        return leader != null && price >= reserve;
    }

    /**
     * Aplica um lance que já foi verificado. O máximo de cada um cobre os lances dos outros sozinho, só
     * até onde precisa.
     *
     * @param extension um lance dado com menos tempo do que isso estica o leilão
     */
    public Result bid(UUID player, double amount, double maximum, Instant now, Duration extension) {
        Instant end = endsAt.isBefore(now.plus(extension)) ? now.plus(extension) : endsAt;
        if (leader == null) {
            return new Result(new Auction(id, claim, seller, start, increment, reserve, amount, player, maximum, end),
                    maximum, 0, List.of(new Bid(player, amount)));
        }
        if (player.equals(leader)) {
            // Quem já está ganhando só aumenta o próprio máximo.
            return new Result(new Auction(id, claim, seller, start, increment, reserve, price, leader, maximum, endsAt),
                    Money.cents(maximum - held), 0, List.of());
        }
        if (maximum > held) {
            double reached = Math.max(amount, Math.min(maximum, Money.cents(held + increment)));
            return new Result(new Auction(id, claim, seller, start, increment, reserve, reached, player, maximum, end),
                    maximum, held, List.of(new Bid(player, reached)));
        }
        double defended = Math.min(held, Money.cents(maximum + increment));
        return new Result(new Auction(id, claim, seller, start, increment, reserve, defended, leader, held, end), 0, 0,
                List.of(new Bid(player, maximum), new Bid(leader, defended)));
    }
}
