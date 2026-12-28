package br.com.terralix.realestate;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimArea;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.utils.Money;
import java.util.Arrays;
import java.util.OptionalDouble;
import org.bukkit.Location;
import org.bukkit.World;

/** Estima quanto vale um terreno, pelo tamanho, pelo lugar, pelo nível e pelo que foi vendido por perto. */
public final class Appraiser {

    /** Quantas vendas por perto bastam para o preço delas entrar na conta. */
    private static final int ENOUGH_SALES = 3;

    /**
     * @param land     o tamanho pelo preço por bloco
     * @param location o que o lugar acrescenta
     * @param upgrades o que o dono gastou em níveis e na loja
     * @param nearby   o preço médio por bloco das vendas por perto, se houver o bastante
     * @param total    a estimativa
     */
    public record Appraisal(double land, double location, double upgrades, OptionalDouble nearby, double total) {
    }

    private final Context context;
    private final Market market;

    Appraiser(Context context, Market market) {
        this.context = context;
        this.market = market;
    }

    public Appraisal appraise(Claim claim) {
        EstateSettings.Appraisal rules = market.settings().appraisal();
        double land = Money.cents(claim.area().blocks() * rules.perBlock());
        World world = context.server().getWorld(claim.area().world());
        double location = 0;
        if (world != null) {
            Location spawn = world.getSpawnLocation();
            double closeness = Math.max(0, 1 - distance(claim.area(), spawn.getX(), spawn.getZ()) / rules.spawnRadius());
            location = Money.percent(land, rules.spawnBonus() * closeness);
        }
        double upgrades = upgrades(claim);
        double own = Money.cents(land + location + upgrades);
        double[] nearby = market.sales.stream()
                .filter(sale -> sale.claim() != claim.id() && sale.area().world().equals(claim.area().world())
                        && distance(claim.area(), centerX(sale.area()), centerZ(sale.area())) <= rules.salesRadius())
                .mapToDouble(Sale::pricePerBlock).toArray();
        if (nearby.length < ENOUGH_SALES) {
            return new Appraisal(land, location, upgrades, OptionalDouble.empty(), own);
        }
        double perBlock = Arrays.stream(nearby).average().orElseThrow();
        return new Appraisal(land, location, upgrades, OptionalDouble.of(perBlock),
                Money.cents((own + perBlock * claim.area().blocks() + upgrades) / 2));
    }

    private double upgrades(Claim claim) {
        Settings settings = context.settings().get();
        double spent = 0;
        for (int level = 2; level <= claim.level() && level <= settings.levels().size(); level++) {
            spent += settings.level(level).price();
        }
        return Money.cents(spent + settings.economy().spentOn(claim.extras()));
    }

    static double centerX(ClaimArea area) {
        return ((double) area.minX() + area.maxX()) / 2;
    }

    static double centerZ(ClaimArea area) {
        return ((double) area.minZ() + area.maxZ()) / 2;
    }

    /** A distância do centro de uma área até um ponto. */
    static double distance(ClaimArea area, double x, double z) {
        return Math.hypot(centerX(area) - x, centerZ(area) - z);
    }
}
