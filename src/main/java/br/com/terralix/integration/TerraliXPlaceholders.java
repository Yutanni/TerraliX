package br.com.terralix.integration;

import br.com.terralix.claims.Claim;
import br.com.terralix.core.Context;
import br.com.terralix.social.progress.ReputationService;
import br.com.terralix.teleport.home.HomeService;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.clip.placeholderapi.expansion.Cleanable;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Os placeholders {@code %terralix_...%}, para placares, chat e listas de outros plugins. */
final class TerraliXPlaceholders extends PlaceholderExpansion implements Cleanable {

    /** O último valor de cada placeholder, por jogador. */
    private final Map<UUID, Map<String, String>> last = new ConcurrentHashMap<>();
    private final Context context;
    private final ReputationService reputation;
    private final HomeService homes;

    TerraliXPlaceholders(Context context, ReputationService reputation, HomeService homes) {
        this.context = context;
        this.reputation = reputation;
        this.homes = homes;
    }

    @Override
    public String getIdentifier() {
        return "terralix";
    }

    @Override
    public String getAuthor() {
        return String.join(", ", context.plugin().getDescription().getAuthors());
    }

    @Override
    public String getVersion() {
        return context.plugin().getDescription().getVersion();
    }

    /** Continua registrado quando o PlaceholderAPI recarrega. */
    @Override
    public boolean persist() {
        return true;
    }

    /**
     * Os dados só podem ser lidos na thread principal. Quem pede em outra, como os plugins de placar,
     * recebe o último valor, e o próximo já fica pronto.
     *
     * @return {@code null} para um nome que não existe, e aí o texto aparece como foi escrito
     */
    @Override
    public @Nullable String onPlaceholderRequest(@Nullable Player player, String name) {
        if (player == null) {
            return "";
        }
        String key = name.toLowerCase(Locale.ROOT);
        if (context.server().isPrimaryThread()) {
            return value(player, key);
        }
        context.tasks().main().execute(() -> {
            String value = player.isOnline() ? value(player, key) : null;
            if (value != null) {
                last.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>()).put(key, value);
            }
        });
        return last.getOrDefault(player.getUniqueId(), Map.of()).getOrDefault(key, "");
    }

    @Override
    public void cleanup(Player player) {
        last.remove(player.getUniqueId());
    }

    private @Nullable String value(Player player, String name) {
        UUID id = player.getUniqueId();
        Optional<Claim> here = Optional.ofNullable(context.claims().at(player.getLocation()));
        return switch (name) {
            case "terrenos" -> String.valueOf(context.claims().ownedBy(id).size());
            case "terrenos_maximo" -> String.valueOf(context.claims().maxClaims(id));
            case "blocos" -> String.valueOf(context.claims().usedBlocks(id));
            case "homes" -> String.valueOf(homes.of(id).size());
            case "reputacao" -> String.valueOf(reputation.cached(id));
            case "titulo" -> LegacyComponentSerializer.legacySection().serialize(reputation.title(reputation.cached(id)));
            case "terreno_atual" -> here.map(Claim::name).orElse("");
            case "terreno_dono" -> here.map(claim -> context.names().of(claim.owner())).orElse("");
            case "terreno_nivel" -> here.map(claim -> context.settings().get().level(claim.level()).name()).orElse("");
            case "terreno_cargo" -> here.map(claim -> LegacyComponentSerializer.legacySection().serialize(
                    context.messages().get().get("cargo." + claim.roleOf(id).id()))).orElse("");
            default -> null;
        };
    }
}
