package br.com.terralix.social.visit;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Uma linha do livro de visitantes: todas as visitas de uma pessoa a um terreno. */
public record GuestRecord(UUID player, int visits, Instant lastVisit, Duration total) {
}
