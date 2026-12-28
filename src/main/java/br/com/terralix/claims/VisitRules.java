package br.com.terralix.claims;

import br.com.terralix.utils.Place;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Quem pode visitar um terreno e como ele se apresenta. Imutável.
 *
 * @param entry   onde o visitante chega, ou {@code null} para um lugar seguro perto do centro
 * @param blocked jogadores que não entram, nem a pé
 * @param guests  jogadores que podem visitar mesmo sem o terreno ser público
 */
public record VisitRules(Mode mode, @Nullable Category category, @Nullable String welcome, @Nullable Place entry,
                         Set<UUID> blocked, Set<UUID> guests) {

    public static final VisitRules CLOSED = new VisitRules(Mode.PRIVATE, null, null, null, Set.of(), Set.of());

    /** Os nomes no banco são os do enum. */
    public enum Mode {
        PRIVATE("privado"),
        PUBLIC("publico"),
        /** Cada visita precisa que alguém do terreno autorize. */
        REQUEST("autorizacao"),
        /** Só quem está na lista de convidados. */
        INVITE("convite");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public static Optional<Mode> byId(String id) {
            for (Mode mode : values()) {
                if (mode.id.equals(id.toLowerCase(Locale.ROOT))) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }
    }

    public enum Category {
        RESIDENCIAL,
        COMERCIAL,
        AGRICOLA,
        CONSTRUCAO,
        TURISTICO;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Category> byId(String id) {
            for (Category category : values()) {
                if (category.id().equals(id.toLowerCase(Locale.ROOT))) {
                    return Optional.of(category);
                }
            }
            return Optional.empty();
        }
    }

    public VisitRules {
        blocked = Set.copyOf(blocked);
        guests = Set.copyOf(guests);
    }

    public VisitRules withMode(Mode newMode) {
        return new VisitRules(newMode, category, welcome, entry, blocked, guests);
    }

    public VisitRules withCategory(@Nullable Category newCategory) {
        return new VisitRules(mode, newCategory, welcome, entry, blocked, guests);
    }

    public VisitRules withWelcome(@Nullable String newWelcome) {
        return new VisitRules(mode, category, newWelcome, entry, blocked, guests);
    }

    public VisitRules withEntry(@Nullable Place newEntry) {
        return new VisitRules(mode, category, welcome, newEntry, blocked, guests);
    }

    /** Uma pessoa está em no máximo uma das listas. */
    public VisitRules withBlocked(UUID player) {
        return new VisitRules(mode, category, welcome, entry, with(blocked, player), without(guests, player));
    }

    public VisitRules withGuest(UUID player) {
        return new VisitRules(mode, category, welcome, entry, without(blocked, player), with(guests, player));
    }

    public VisitRules without(UUID player) {
        return new VisitRules(mode, category, welcome, entry, without(blocked, player), without(guests, player));
    }

    private static Set<UUID> with(Set<UUID> players, UUID player) {
        Set<UUID> changed = new HashSet<>(players);
        changed.add(player);
        return changed;
    }

    private static Set<UUID> without(Set<UUID> players, UUID player) {
        Set<UUID> changed = new HashSet<>(players);
        changed.remove(player);
        return changed;
    }
}
