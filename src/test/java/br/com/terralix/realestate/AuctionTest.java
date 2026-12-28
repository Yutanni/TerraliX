package br.com.terralix.realestate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.terralix.realestate.Auction.Bid;
import br.com.terralix.realestate.Auction.Result;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuctionTest {

    private static final UUID SELLER = new UUID(0, 1);
    private static final UUID ANA = new UUID(0, 2);
    private static final UUID BIA = new UUID(0, 3);
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final Duration EXTENSION = Duration.ofMinutes(1);

    private final Auction fresh = Auction.open(1, SELLER, 100, 10, 150, NOW.plus(Duration.ofHours(1)));

    private Result bid(Auction auction, UUID player, double amount, double maximum) {
        return auction.bid(player, amount, maximum, NOW, EXTENSION);
    }

    @Test
    void oPrimeiroLanceGuardaOMaximoMasSoValeOQueFoiDado() {
        Result result = bid(fresh, ANA, 100, 300);

        assertEquals(100, result.auction().price());
        assertEquals(300, result.charge());
        assertEquals(0, result.refund());
        assertEquals(110, result.auction().minimumBid());
        assertFalse(result.auction().reachesReserve());
    }

    @Test
    void oMaximoDoLiderCobreUmLanceMenor() {
        Result result = bid(bid(fresh, ANA, 100, 300).auction(), BIA, 200, 200);

        assertTrue(result.auction().isLedBy(ANA));
        assertEquals(210, result.auction().price());
        assertEquals(0, result.charge());
        assertEquals(List.of(new Bid(BIA, 200), new Bid(ANA, 210)), result.bids());
        assertTrue(result.auction().reachesReserve());
    }

    @Test
    void umEmpateFicaComQuemChegouAntes() {
        Result result = bid(bid(fresh, ANA, 100, 300).auction(), BIA, 300, 300);

        assertTrue(result.auction().isLedBy(ANA));
        assertEquals(300, result.auction().price());
    }

    @Test
    void quemPassaDoMaximoPagaSoOAumento() {
        Result result = bid(bid(fresh, ANA, 100, 300).auction(), BIA, 110, 500);

        assertTrue(result.auction().isLedBy(BIA));
        assertEquals(310, result.auction().price());
        assertEquals(500, result.charge());
        assertEquals(300, result.refund());
    }

    @Test
    void oLiderAumentaOMaximoSemSubirOPreco() {
        Result result = bid(bid(fresh, ANA, 100, 300).auction(), ANA, 100, 450);

        assertEquals(100, result.auction().price());
        assertEquals(150, result.charge());
        assertEquals(List.of(), result.bids());
    }

    @Test
    void umLanceNoFimEsticaOLeilao() {
        Auction ending = Auction.open(1, SELLER, 100, 10, 0, NOW.plusSeconds(5));

        assertEquals(NOW.plus(EXTENSION), bid(ending, ANA, 100, 100).auction().endsAt());
        assertEquals(fresh.endsAt(), bid(fresh, ANA, 100, 100).auction().endsAt());
    }

    @Test
    void asParcelasSomamAEntradaEOsJuros() {
        Plan plan = new Plan(20, 4, 7, 10);

        assertEquals(200, plan.downPayment(1000));
        assertEquals(220, plan.installment(1000));
        assertEquals(1080, plan.total(1000));
    }
}
