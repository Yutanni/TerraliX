package br.com.terralix.realestate;

import br.com.terralix.utils.Place;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Um terreno anunciado. Imutável. Durante um leilão, o preço é o lance inicial.
 *
 * @param claim     o id do terreno, que também é o do anúncio
 * @param official  se quem vende é o servidor, e o dinheiro sai de circulação
 * @param category  um dos ids do config.yml
 * @param plan      as condições para pagar em parcelas, ou {@code null} se é só à vista
 * @param points    os pontos de vista da visita guiada
 * @param featuredUntil até quando está em destaque
 */
public record Listing(long claim, UUID seller, boolean official, double price, String title,
                      String description, String category, boolean negotiable, @Nullable Plan plan, List<Place> points,
                      Instant featuredUntil, Instant createdAt) {

    public Listing {
        points = List.copyOf(points);
    }

    public static Listing of(long claim, UUID seller, double price, String category) {
        return new Listing(claim, seller, false, price, "", "", category, true, null, List.of(), Instant.EPOCH,
                Instant.now());
    }

    public boolean isFeatured() {
        return featuredUntil.isAfter(Instant.now());
    }

    public Listing withPrice(double newPrice) {
        return new Listing(claim, seller, official, newPrice, title, description, category, negotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withTitle(String newTitle) {
        return new Listing(claim, seller, official, price, newTitle, description, category, negotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withDescription(String newDescription) {
        return new Listing(claim, seller, official, price, title, newDescription, category, negotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withCategory(String newCategory) {
        return new Listing(claim, seller, official, price, title, description, newCategory, negotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withNegotiable(boolean newNegotiable) {
        return new Listing(claim, seller, official, price, title, description, category, newNegotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withOfficial(boolean newOfficial) {
        return new Listing(claim, seller, newOfficial, price, title, description, category, negotiable, plan,
                points, featuredUntil, createdAt);
    }

    public Listing withPlan(@Nullable Plan newPlan) {
        return new Listing(claim, seller, official, price, title, description, category, negotiable, newPlan,
                points, featuredUntil, createdAt);
    }

    public Listing withPoint(Place point) {
        List<Place> changed = new ArrayList<>(points);
        changed.add(point);
        return withPoints(changed);
    }

    public Listing withPoints(List<Place> newPoints) {
        return new Listing(claim, seller, official, price, title, description, category, negotiable, plan,
                newPoints, featuredUntil, createdAt);
    }

    public Listing featuredUntil(Instant until) {
        return new Listing(claim, seller, official, price, title, description, category, negotiable, plan,
                points, until, createdAt);
    }
}
