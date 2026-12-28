package br.com.terralix.integration.map;

import java.util.List;

/** Um plugin de mapa. Roda na thread principal. */
interface MapLayer {

    String CLAIMS = "terralix_terrenos";
    String SALES = "terralix_a_venda";

    /** Troca tudo o que o mapa mostra do TerraliX. */
    void show(List<MapArea> areas, Names names);

    void clear();

    /** Os nomes das duas camadas, que quem olha o mapa liga e desliga. */
    record Names(String claims, String sales) {
    }
}
