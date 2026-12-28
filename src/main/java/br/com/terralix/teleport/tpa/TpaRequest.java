package br.com.terralix.teleport.tpa;

import java.time.Instant;
import java.util.UUID;

/**
 * Um pedido de teleporte que ainda não teve resposta.
 *
 * @param here se é o alvo que vai até quem pediu ({@code /tpahere})
 */
public record TpaRequest(UUID requester, UUID target, boolean here, Instant createdAt, long expiresAt) {

    public UUID traveler() {
        return here ? target : requester;
    }

    public UUID host() {
        return here ? requester : target;
    }

    public boolean involves(UUID player) {
        return requester.equals(player) || target.equals(player);
    }
}
