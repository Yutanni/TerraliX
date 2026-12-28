package br.com.terralix.integration.map;

import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.bukkit.Server;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/**
 * Só é carregada quando o BlueMap está no servidor. Ele liga depois dos outros plugins e pode ser
 * recarregado sozinho, então o que deve aparecer fica guardado para quando ele voltar.
 */
final class BlueMapLayer implements MapLayer {

    private static final float BORDER = 0.9f;

    private final Server server;
    private final Consumer<BlueMapAPI> whenReady;

    private List<MapArea> areas = List.of();
    private @Nullable Names names;

    BlueMapLayer(Server server, Executor mainThread) {
        this.server = server;
        this.whenReady = api -> mainThread.execute(() -> draw(api));
        BlueMapAPI.onEnable(whenReady);
    }

    @Override
    public void show(List<MapArea> newAreas, Names newNames) {
        areas = List.copyOf(newAreas);
        names = newNames;
        BlueMapAPI.getInstance().ifPresent(this::draw);
    }

    private void draw(BlueMapAPI api) {
        Names labels = names;
        if (labels == null) {
            return;
        }
        for (World world : server.getWorlds()) {
            api.getWorld(world).ifPresent(view -> {
                List<MapArea> here = areas.stream().filter(area -> area.area().world().equals(world.getUID())).toList();
                float height = world.getSeaLevel() + 1;
                for (BlueMapMap map : view.getMaps()) {
                    map.getMarkerSets().put(CLAIMS, set(labels.claims(), 10,
                            here.stream().filter(area -> !area.forSale()).toList(), height));
                    map.getMarkerSets().put(SALES, set(labels.sales(), 11,
                            here.stream().filter(MapArea::forSale).toList(), height));
                }
            });
        }
    }

    private static MarkerSet set(String name, int order, List<MapArea> areas, float height) {
        MarkerSet set = MarkerSet.builder().label(name).sorting(order).build();
        for (MapArea area : areas) {
            // Sem o teste de profundidade, o terreno aparece mesmo com montanhas na frente.
            set.put(area.key(), ShapeMarker.builder().label(area.title()).detail(area.detail())
                    .shape(Shape.createRect(area.area().minX(), area.area().minZ(), area.area().maxX() + 1.0,
                            area.area().maxZ() + 1.0), height)
                    .centerPosition().depthTestEnabled(false).lineWidth(area.forSale() ? 4 : 2)
                    .lineColor(new Color(area.color(), BORDER)).fillColor(new Color(area.color(), area.forSale() ? 0.35f : 0.2f))
                    .build());
        }
        return set;
    }

    @Override
    public void clear() {
        BlueMapAPI.unregisterListener(whenReady);
        BlueMapAPI.getInstance().ifPresent(api -> api.getMaps().forEach(map -> {
            map.getMarkerSets().remove(CLAIMS);
            map.getMarkerSets().remove(SALES);
        }));
    }
}
