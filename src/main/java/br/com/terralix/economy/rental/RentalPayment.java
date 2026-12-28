package br.com.terralix.economy.rental;

import java.time.Instant;
import java.util.UUID;

/** Uma linha do histórico de pagamentos. {@code place} guarda o nome que o lugar tinha. */
public record RentalPayment(String place, UUID payer, UUID receiver, double amount, Kind kind, Instant paidAt) {

    /** Os nomes vão para o banco. A caução fica com o plugin: nela, quem paga e quem recebe é o inquilino. */
    public enum Kind { RENT, RENEWAL, REFUND, FINE, DEPOSIT, DEPOSIT_RETURN, DEPOSIT_KEPT }
}
