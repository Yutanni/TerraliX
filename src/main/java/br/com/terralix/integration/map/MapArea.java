package br.com.terralix.integration.map;

import br.com.terralix.claims.ClaimArea;

/**
 * Um terreno como o mapa mostra, sem nada que dependa do plugin de mapa.
 *
 * @param color  vermelho, verde e azul, em hexadecimal
 * @param title  uma linha, já em HTML
 * @param detail o cartão que abre com um clique, já em HTML
 */
record MapArea(long claim, ClaimArea area, int color, boolean forSale, String title, String detail) {

    String key() {
        return "terreno_" + claim;
    }
}
