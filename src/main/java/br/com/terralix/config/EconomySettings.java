package br.com.terralix.config;

import br.com.terralix.claims.Extras;
import br.com.terralix.economy.ShopItem;
import br.com.terralix.permissions.ClaimRole;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A seção {@code economia} do config.yml.
 *
 * @param vaultRole menor cargo que tira dinheiro do cofre de um terreno
 */
public record EconomySettings(double createPerBlock, double expandPerBlock, Map<ShopItem, Offer> shop, ClaimRole vaultRole) {

    /**
     * @param amount  quanto vem em cada compra
     * @param maximum quanto se pode acumular; 0 tira o item da loja
     */
    public record Offer(int amount, double price, int maximum) {
    }

    public EconomySettings {
        shop = Map.copyOf(shop);
    }

    /** Quanto custou o que foi comprado para um terreno, pelos preços de hoje. */
    public double spentOn(Extras extras) {
        double spent = 0;
        for (ShopItem item : List.of(ShopItem.AREA, ShopItem.MEMBERS, ShopItem.SUBDIVISIONS)) {
            Offer offer = shop.get(item);
            spent += offer == null ? 0 : (double) item.bought(extras) / offer.amount() * offer.price();
        }
        return spent;
    }

    static EconomySettings from(YamlReader read) {
        Map<ShopItem, Offer> shop = new EnumMap<>(ShopItem.class);
        for (ShopItem item : ShopItem.values()) {
            String path = "economia.loja." + item.id();
            shop.put(item, new Offer(read.integer(path + ".quantidade", 1, 1_000_000), read.money(path + ".preco"),
                    read.integer(path + ".maximo", 0, 100_000_000)));
        }
        return new EconomySettings(read.money("economia.criar-por-bloco"), read.money("economia.expandir-por-bloco"), shop,
                read.role("economia.cofre.cargo-para-retirar"));
    }
}
