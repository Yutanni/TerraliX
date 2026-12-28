package br.com.terralix.realestate;

import java.time.Instant;
import java.util.UUID;

/**
 * Um valor oferecido por um terreno, esperando a resposta de um dos lados.
 *
 * @param blocks o tamanho do terreno quando o valor foi oferecido
 * @param turn   quem deve responder: um valor de quem compra espera quem vende, e uma contraproposta, o contrário
 */
public record Proposal(long id, long claim, UUID buyer, double price, long blocks, Turn turn, Instant expiresAt) {

    public enum Turn { SELLER, BUYER }

    Proposal withId(long newId) {
        return new Proposal(newId, claim, buyer, price, blocks, turn, expiresAt);
    }

    Proposal countered(double newPrice, long newBlocks, Instant until) {
        return new Proposal(id, claim, buyer, newPrice, newBlocks, turn == Turn.SELLER ? Turn.BUYER : Turn.SELLER, until);
    }
}
