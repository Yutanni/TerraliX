package br.com.terralix.integration.map;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.component;
import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.claims.ClaimColor;
import br.com.terralix.claims.ClaimFlag;
import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.claims.VisitRules;
import br.com.terralix.commands.CommandSupport;
import br.com.terralix.config.MapSettings;
import br.com.terralix.config.Settings;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.economy.Payments;
import br.com.terralix.realestate.Estate;
import br.com.terralix.realestate.ListingService;
import br.com.terralix.social.visit.ClaimStats;
import br.com.terralix.social.visit.VisitBook;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Collectors;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Mostra os terrenos nos plugins de mapa que estiverem no servidor. Sem nenhum, não faz nada. */
public final class ClaimMap implements Module {

    public static final String MODULE = "mapa";

    private static final int OPEN = 0x00FB9A;
    private static final int CLOSED = 0x9B6BFF;
    private static final int SALE = 0xFFC93C;

    private final List<MapLayer> layers = new ArrayList<>();
    private final Context context;
    private final Estate estate;
    private final VisitBook visits;
    private final Payments payments;

    private List<MapArea> shown = List.of();
    private MapLayer.@Nullable Names names;
    private @Nullable BukkitTask clock;

    public ClaimMap(Context context, Estate estate, VisitBook visits, Payments payments) {
        this.context = context;
        this.estate = estate;
        this.visits = visits;
        this.payments = payments;
    }

    @Override
    public String id() {
        return MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    /** As classes de cada mapa só são carregadas quando ele existe. */
    @Override
    public void enable() {
        Settings.Integrations wanted = context.settings().get().integrations();
        if (wanted.squaremap() && isInstalled("squaremap")) {
            layers.add(new SquaremapLayer(context.server()));
        }
        if (wanted.blueMap() && isInstalled("BlueMap")) {
            layers.add(new BlueMapLayer(context.server(), context.tasks().main()));
        }
        if (!layers.isEmpty()) {
            names = new MapLayer.Names(html("mapa-web.camada-terrenos"), html("mapa-web.camada-vendas"));
            // O primeiro desenho espera os outros módulos, que ligam depois deste.
            context.tasks().main().execute(() -> refresh(true));
            clock = context.tasks().repeat(context.settings().get().map().refresh(), () -> refresh(false));
        }
    }

    private boolean isInstalled(String plugin) {
        return context.server().getPluginManager().isPluginEnabled(plugin);
    }

    @Override
    public void disable() {
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
        layers.forEach(layer -> safely(layer::clear));
        layers.clear();
        shown = List.of();
    }

    private void refresh(boolean force) {
        MapLayer.Names labels = names;
        if (labels == null || layers.isEmpty()) {
            return;
        }
        List<MapArea> areas = areas();
        if (force || !areas.equals(shown)) {
            shown = areas;
            layers.forEach(layer -> safely(() -> layer.show(areas, labels)));
        }
    }

    /** Um problema no plugin de mapa não pode derrubar os terrenos. */
    private void safely(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError e) {
            context.logger().log(Level.WARNING, "O plugin de mapa recusou os terrenos.", e);
        }
    }

    List<MapArea> areas() {
        Settings settings = context.settings().get();
        return context.claims().all().stream()
                .filter(claim -> settings.flags().isOn(claim, ClaimFlag.MAP))
                .filter(claim -> settings.map().closed() || isOpen(claim) || offer(claim).isPresent())
                .sorted(Comparator.comparingLong(Claim::id)).map(claim -> area(claim, settings.map())).toList();
    }

    private static boolean isOpen(Claim claim) {
        return claim.visiting().mode() == VisitRules.Mode.PUBLIC;
    }

    private Optional<ListingService.Offer> offer(Claim claim) {
        return context.isActive(Estate.MODULE) ? estate.listings().offer(claim.id()) : Optional.empty();
    }

    private MapArea area(Claim claim, MapSettings settings) {
        Optional<ListingService.Offer> offer = offer(claim);
        int color = offer.isPresent() ? SALE : ClaimColor.byId(claim.color()).map(c -> c.glow().asRGB())
                .orElse(isOpen(claim) ? OPEN : CLOSED);
        TagResolver about = TagResolver.resolver(unparsed("terreno", claim.name()),
                unparsed("dono", context.names().of(claim.owner())));
        List<String> lines = new ArrayList<>();
        lines.add(html("mapa-web.tamanho", unparsed("largura", String.valueOf(claim.area().width())),
                unparsed("comprimento", String.valueOf(claim.area().length())),
                unparsed("blocos", CommandSupport.number(claim.area().blocks())),
                unparsed("nivel", context.settings().get().level(claim.level()).name())));
        if (!claim.members().isEmpty()) {
            lines.add(html(settings.members() ? "mapa-web.membros-nomes" : "mapa-web.membros",
                    unparsed("quantidade", String.valueOf(claim.members().size())),
                    unparsed("nomes", claim.members().keySet().stream().map(context.names()::of)
                            .sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", ")))));
        }
        lines.add(html("mapa-web.visitas", component("acesso",
                context.messages().get().get("acesso.nome." + claim.visiting().mode().id()))));
        ClaimStats stats = visits.stats(claim);
        if (stats.ratings() > 0) {
            lines.add(html("mapa-web.nota", unparsed("nota", CommandSupport.stars(stats.average())),
                    unparsed("quantidade", String.valueOf(stats.ratings()))));
        }
        String sale = offer.map(found -> html(estate.listings().isInAuction(claim) ? "mapa-web.leilao" : "mapa-web.venda",
                unparsed("preco", payments.format(estate.listings().price(found))),
                unparsed("id", String.valueOf(claim.id())))).orElse("");
        return new MapArea(claim.id(), claim.area(), color, offer.isPresent(), html("mapa-web.titulo", about),
                card(claim, color, html("mapa-web.dono", about), lines, sale));
    }

    /** Uma faixa com a cor do terreno, o nome dele e uma informação por linha. */
    private static String card(Claim claim, int color, String owner, List<String> lines, String sale) {
        StringBuilder card = new StringBuilder("<div style=\"min-width:170px;border-left:5px solid ")
                .append(String.format("#%06x", color)).append(";padding-left:9px;line-height:1.5\">")
                .append("<div style=\"font-size:1.2em;font-weight:bold\">").append(escape(claim.name())).append("</div>")
                .append("<div style=\"opacity:.75;margin-bottom:5px\">").append(owner).append("</div>");
        lines.forEach(line -> card.append("<div>").append(line).append("</div>"));
        if (!sale.isEmpty()) {
            card.append("<div style=\"margin-top:6px;font-weight:bold\">").append(sale).append("</div>");
        }
        return card.append("</div>").toString();
    }

    /** Um texto do messages.yml, sem cores e seguro para uma página: nele há nomes escritos por jogadores. */
    private String html(String key, TagResolver... placeholders) {
        return escape(PlainTextComponentSerializer.plainText().serialize(context.messages().get().get(key, placeholders)));
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
