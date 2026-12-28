package br.com.terralix.social.visit;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.VisitRules.Category;
import br.com.terralix.claims.VisitRules.Mode;
import br.com.terralix.core.Context;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** A central: procura entre os terrenos que recebem visitas. */
public final class ClaimDirectory {

    public enum Order {
        /** Quem recebeu mais pessoas diferentes. */
        POPULARES,
        VISITAS,
        NOTAS,
        NOVOS,
        NOME;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Order> byId(String id) {
            return Arrays.stream(values()).filter(order -> order.id().equalsIgnoreCase(id)).findFirst();
        }
    }

    /** Textos vazios e valores nulos não filtram. */
    public record Query(String name, String owner, @Nullable Category category, Order order) {

        public static final Query ALL = new Query("", "", null, Order.POPULARES);
    }

    private final Context context;
    private final VisitBook book;

    public ClaimDirectory(Context context, VisitBook book) {
        this.context = context;
        this.book = book;
    }

    /** Terrenos públicos e os que recebem mediante autorização. */
    public List<Claim> search(Query query) {
        return context.claims().all().stream()
                .filter(claim -> claim.visiting().mode() == Mode.PUBLIC || claim.visiting().mode() == Mode.REQUEST)
                .filter(claim -> query.category() == null || query.category() == claim.visiting().category())
                .filter(claim -> contains(claim.name(), query.name()))
                .filter(claim -> query.owner().isEmpty() || contains(context.names().of(claim.owner()), query.owner()))
                .sorted(comparator(query.order()).thenComparing(Claim::id))
                .toList();
    }

    private static boolean contains(String text, String part) {
        return part.isEmpty() || text.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT));
    }

    private Comparator<Claim> comparator(Order order) {
        return switch (order) {
            case POPULARES -> Comparator.<Claim>comparingInt(claim -> book.stats(claim).visitors()).reversed();
            case VISITAS -> Comparator.<Claim>comparingInt(claim -> book.stats(claim).visits()).reversed();
            case NOTAS -> Comparator.<Claim>comparingDouble(claim -> book.stats(claim).average()).reversed()
                    .thenComparing(Comparator.<Claim>comparingInt(claim -> book.stats(claim).ratings()).reversed());
            case NOVOS -> Comparator.comparing(Claim::createdAt).reversed();
            case NOME -> Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER);
        };
    }

    /**
     * Encontra terrenos pelo que um jogador digitou: o número deles, com ou sem #, ou o nome. Um nome
     * igual vem antes de um parecido.
     */
    public List<Claim> find(Player player, String text) {
        String number = text.startsWith("#") ? text.substring(1) : text;
        if (!number.isEmpty() && number.length() < 18 && number.chars().allMatch(c -> c >= '0' && c <= '9')) {
            Optional<Claim> byId = context.claims().byId(Long.parseLong(number));
            if (byId.isPresent()) {
                return List.of(byId.get());
            }
        }
        List<Claim> known = context.claims().all().stream().filter(claim -> mayKnow(player, claim)).toList();
        List<Claim> exact = known.stream().filter(claim -> claim.name().equalsIgnoreCase(text)).toList();
        return exact.isEmpty() ? known.stream().filter(claim -> contains(claim.name(), text)).toList() : exact;
    }

    /** Um terreno fechado não aparece para quem não tem nada a ver com ele. */
    private boolean mayKnow(Player player, Claim claim) {
        return claim.visiting().mode() != Mode.PRIVATE && claim.visiting().mode() != Mode.INVITE
                || context.access().mayArrive(player, claim, null);
    }

    /** Nomes para sugerir enquanto o jogador digita. */
    public List<String> names(Player player) {
        return context.claims().all().stream().filter(claim -> mayKnow(player, claim)).map(Claim::name).distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }
}
