package dev.ember2d.editor.map;

import dev.ember2d.editor.map.MapDocument.LayerInfo;
import dev.ember2d.editor.map.MapDocument.LayerKind;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The order the game draws a map in (F-056), for the Draw Order view: per render layer, the map layers drawn on it
 * (Tiled order) followed by that render layer's sprites. It follows the runtime's {@code TileMapRenderer}: a layer
 * goes to its own or its group's {@code renderLayer} (default {@code world}); a name the game does not have falls
 * back to {@code world}, else the first render layer; hidden layers and the {@code collision} layer are not drawn;
 * object layers draw nothing.
 */
final class DrawOrder {

    /** One render layer: the map layers drawn on it (paths, in order); its sprites always come after them. */
    record DrawOrderEntry(String renderLayer, List<String> mapLayers, boolean sprites) {
    }

    private DrawOrder() {
    }

    /** The draw order for the given render layers (in the game's order). */
    static List<DrawOrderEntry> of(MapDocument map, List<String> renderLayers) {
        List<LayerInfo> layers = map.layers();
        List<List<String>> drawn = new ArrayList<>();
        for (int i = 0; i < renderLayers.size(); i++) {
            drawn.add(new ArrayList<>());
        }
        for (LayerInfo layer : layers) {
            if (layer.kind() != LayerKind.TILES && layer.kind() != LayerKind.IMAGE) {
                continue;
            }
            if (!visible(layer, layers) || MapDocument.COLLISION_LAYER.equals(layer.name())) {
                continue;
            }
            int target = resolve(layer.effectiveRenderLayer(), renderLayers);
            if (target >= 0) {
                drawn.get(target).add(layer.path());
            }
        }
        List<DrawOrderEntry> out = new ArrayList<>();
        for (int i = 0; i < renderLayers.size(); i++) {
            out.add(new DrawOrderEntry(renderLayers.get(i), List.copyOf(drawn.get(i)), true));
        }
        return out;
    }

    private static int resolve(String target, List<String> renderLayers) {
        int i = renderLayers.indexOf(target);
        if (i >= 0) {
            return i;
        }
        i = renderLayers.indexOf(MapDocument.DEFAULT_RENDER_LAYER);
        return i >= 0 ? i : renderLayers.isEmpty() ? -1 : 0;
    }

    private static boolean visible(LayerInfo layer, List<LayerInfo> all) {
        String path = layer.path();
        for (LayerInfo l : all) {
            if (!l.visible() && (l.path().equals(path) || path.startsWith(l.path() + "/"))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The render layer order the Scene View assumes (F-050) when the game's own is not known: the map's names in
     * Tiled order, then {@code world}, then names only sprites use.
     */
    static List<String> assumedRenderLayers(MapDocument map, List<String> spriteLayers) {
        Set<String> names = new LinkedHashSet<>();
        for (LayerInfo layer : map.layers()) {
            if (layer.kind() != LayerKind.GROUP) {
                names.add(layer.effectiveRenderLayer());
            }
        }
        names.add(MapDocument.DEFAULT_RENDER_LAYER);
        names.addAll(spriteLayers);
        return List.copyOf(names);
    }
}
