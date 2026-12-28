package br.com.terralix.permissions.invite;

import br.com.terralix.permissions.ClaimRole;
import java.time.Instant;
import java.util.UUID;

/** Um convite para fazer parte de um terreno. */
public record Invite(long id, long claim, UUID player, UUID invitedBy, ClaimRole role, Status status,
                     Instant createdAt, Instant expiresAt) {

    /** Os nomes vão para o banco: não os mude. */
    public enum Status { PENDING, ACCEPTED, DECLINED, CANCELLED, EXPIRED }

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
