package br.com.terralix.realestate;

/** Por que a imobiliária recusou um pedido. Os textos ficam em {@code imobiliaria.problema}. */
public enum Problem {
    NOT_LISTED("sem-anuncio"),
    OWN("seu"),
    RENTED("alugado"),
    PLEDGED("comprometido"),
    CHANGED("mudou"),
    TOO_MANY_LISTINGS("muitos-anuncios"),
    TOO_MANY_CLAIMS("limite-terrenos"),
    OVER_BALANCE("limite-blocos"),
    IN_DEBT("divida"),
    IN_AUCTION("em-leilao"),
    NO_AUCTION("sem-leilao"),
    HAS_BIDS("tem-lances"),
    LOW_BID("lance-baixo"),
    NOT_NEGOTIABLE("nao-negocia"),
    NO_PROPOSAL("sem-proposta"),
    ALREADY_PROPOSED("ja-propos"),
    TOO_MANY_PROPOSALS("muitas-propostas"),
    BUYER_WITHOUT_MONEY("comprador-sem-dinheiro"),
    NO_PLAN("so-a-vista");

    private final String id;

    Problem(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
