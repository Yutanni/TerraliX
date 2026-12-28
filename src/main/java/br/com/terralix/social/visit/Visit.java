package br.com.terralix.social.visit;

import java.time.Instant;
import java.util.UUID;

/** Uma visita que terminou. */
public record Visit(long claim, UUID visitor, Instant enteredAt, Instant leftAt) {
}
