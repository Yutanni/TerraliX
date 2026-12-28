package br.com.terralix.social.mail;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Uma mensagem guardada para um jogador.
 *
 * @param from {@code null} se é um aviso do plugin; nesse caso {@code body} está no formato MiniMessage
 */
public record Mail(long id, @Nullable UUID from, String body, Instant sentAt, boolean read) {
}
