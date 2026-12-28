package br.com.terralix.economy.vault;

import java.time.Instant;
import java.util.UUID;

/** @param amount negativo quando alguém retirou */
public record VaultEntry(UUID player, double amount, Instant when) {
}
