package br.com.terralix.realestate;

import br.com.terralix.claims.ClaimArea;
import java.time.Instant;
import java.util.UUID;

/**
 * Uma venda concluída. Guarda como o terreno era, porque ele pode mudar ou sumir depois.
 *
 * @param place o nome do terreno no dia da venda
 * @param price o preço todo; em uma venda parcelada, com os juros
 */
public record Sale(long id, long claim, String place, ClaimArea area, UUID seller, UUID buyer, boolean official,
                   Kind kind, double price, double tax, Instant soldAt) {

    public enum Kind {
        DIRECT("direta"), PROPOSAL("proposta"), AUCTION("leilao"), FINANCED("parcelada");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    Sale withId(long newId) {
        return new Sale(newId, claim, place, area, seller, buyer, official, kind, price, tax, soldAt);
    }

    public double pricePerBlock() {
        return price / area.blocks();
    }

    public boolean involves(UUID player) {
        return seller.equals(player) || buyer.equals(player);
    }
}
