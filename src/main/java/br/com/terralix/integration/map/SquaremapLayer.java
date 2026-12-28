package br.com.terralix.integration.map;

import java.awt.Color;
import java.util.List;
import org.bukkit.Server;
import org.bukkit.World;
import xyz.jpenilla.squaremap.api.BukkitAdapter;
import xyz.jpenilla.squaremap.api.Key;
import xyz.jpenilla.squaremap.api.LayerProvider;
import xyz.jpenilla.squaremap.api.MapWorld;
import xyz.jpenilla.squaremap.api.Point;
import xyz.jpenilla.squaremap.api.Registry;
import xyz.jpenilla.squaremap.api.SimpleLayerProvider;
import xyz.jpenilla.squaremap.api.Squaremap;
import xyz.jpenilla.squaremap.api.SquaremapProvider;
import xyz.jpenilla.squaremap.api.marker.Marker;
import xyz.jpenilla.squaremap.api.marker.MarkerOptions;

/** Só é carregada quando o squaremap está no servidor. */
final class SquaremapLayer implements MapLayer {

    private final Server server;
    private final Squaremap map = SquaremapProvider.get();

    SquaremapLayer(Server server) {
        this.server = server;
    }

    @Override
    public void show(List<MapArea> areas, Names names) {
        for (World world : server.getWorlds()) {
            map.getWorldIfEnabled(BukkitAdapter.worldIdentifier(world)).ifPresent(view -> {
                List<MapArea> here = areas.stream().filter(area -> area.area().world().equals(world.getUID())).toList();
                replace(view, CLAIMS, names.claims(), 10, here.stream().filter(area -> !area.forSale()).toList());
                replace(view, SALES, names.sales(), 11, here.stream().filter(MapArea::forSale).toList());
            });
        }
    }

    private static void replace(MapWorld world, String id, String name, int order, List<MapArea> areas) {
        SimpleLayerProvider layer = SimpleLayerProvider.builder(name).showControls(true).defaultHidden(false)
                .layerPriority(order).zIndex(order).build();
        areas.forEach(area -> layer.addMarker(Key.of(area.key()), marker(area)));
        remove(world, id);
        world.layerRegistry().register(Key.of(id), layer);
    }

    private static Marker marker(MapArea area) {
        Color color = new Color(area.color());
        // O bloco do canto também é do terreno, e no mapa a borda dele fica um bloco depois.
        return Marker.rectangle(Point.of(area.area().minX(), area.area().minZ()),
                        Point.of(area.area().maxX() + 1.0, area.area().maxZ() + 1.0))
                .markerOptions(MarkerOptions.builder().strokeColor(color).strokeWeight(area.forSale() ? 4 : 2)
                        .fillColor(color).fillOpacity(area.forSale() ? 0.35 : 0.2)
                        .hoverTooltip(area.title()).clickTooltip(area.detail()));
    }

    private static void remove(MapWorld world, String id) {
        Registry<LayerProvider> layers = world.layerRegistry();
        if (layers.hasEntry(Key.of(id))) {
            layers.unregister(Key.of(id));
        }
    }

    @Override
    public void clear() {
        for (MapWorld world : map.mapWorlds()) {
            remove(world, CLAIMS);
            remove(world, SALES);
        }
    }
}
