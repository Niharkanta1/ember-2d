package dev.ember2d.kit.procgen.paint;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The plainest painter (F-040, step {@code tiles}): one tile per cell kind, or a random one of a list, on a layer.
 * <pre>{"step": "tiles", "layer": "walls", "tiles": {"wall": [43, 44, 52]}, "properties": {"renderLayer": "floor"}}</pre>
 * Tile ids are Tiled global ids in the pipeline's tile source map. Kinds not listed stay empty on the layer.
 */
@PublicApi
public final class KindTiles implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        TileLayers.Layer layer = c.layers().layer(p.getString("layer"));
        JsonValue props = p.get("properties");
        if (props != null) {
            for (JsonValue e = props.child; e != null; e = e.next) {
                layer.properties.put(e.name, e.asString());
            }
        }
        IntGrid g = c.grid();
        int[][] byKind = new int[c.kinds().size()][];
        for (JsonValue e = p.get("tiles").child; e != null; e = e.next) {
            byKind[c.kinds().id(e.name)] = e.isArray() ? e.asIntArray() : new int[] {e.asInt()};
        }
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                int[] tiles = byKind[g.get(x, y)];
                if (tiles != null) {
                    layer.set(x, y, tiles.length == 1 ? tiles[0] : tiles[c.rng().nextInt(tiles.length)]);
                }
            }
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        if (p.getString("layer", null) == null) {
            problems.add("needs \"layer\"");
        }
        JsonValue tiles = p.get("tiles");
        if (tiles == null || !tiles.isObject()) {
            problems.add("needs \"tiles\": {kind: tile id or [ids]}");
            return;
        }
        ObjectMap<String, Boolean> seen = new ObjectMap<>();
        for (JsonValue e = tiles.child; e != null; e = e.next) {
            if (!kinds.has(e.name)) {
                problems.add("tiles." + e.name + ": unknown cell kind; kinds: " + kinds.names());
            }
            seen.put(e.name, true);
        }
    }
}
