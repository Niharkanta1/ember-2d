package dev.ember2d.kit.procgen.paint;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The painting steps (F-040):
 * <ul>
 *   <li>{@code paint} with a Wang set: {@code {"step": "paint", "tileset": "tiles.cave.tsx", "wangSet": "cave",
 *       "firstgid": 1, "layer": "ground", "terrains": {"floor": "dirt", "wall": "rock"}}}: the tileset is a
 *       {@code text} asset (the TSX), {@code terrains} maps cell kinds to the set's colours (kinds not listed stay
 *       empty), {@code firstgid} is the tileset's first global id in the pipeline's tile source map;</li>
 *   <li>{@code autotile} with a bitmask table: {@code {"step": "autotile", "table": "tiles/walls.autotile",
 *       "kinds": ["wall"], "firstgid": 1, "layer": "walls"}}: cells of those kinds are the table's terrain;</li>
 *   <li>{@code decorate}: {@code {"step": "decorate", "layer": "decor", "tiles": [61, 62], "on": "floor",
 *       "nextTo": "wall", "chance": 0.1}}: scatters tiles (global ids) on cells of a kind, optionally only next to
 *       another kind, where the layer is still empty.</li>
 * </ul>
 * Every step may give the layer {@code properties} (for example {@code renderLayer}).
 */
@PublicApi
public final class PaintSteps {

    private PaintSteps() {
    }

    public static void register(StepRegistry r) {
        r.step("paint", WangPaint::new);
        r.step("autotile", TablePaint::new);
        r.step("decorate", Decorate::new);
    }

    static TileLayers.Layer layer(GenContext c) {
        TileLayers.Layer layer = c.layers().layer(c.params().getString("layer"));
        JsonValue props = c.params().get("properties");
        if (props != null) {
            for (JsonValue e = props.child; e != null; e = e.next) {
                layer.properties.put(e.name, e.asString());
            }
        }
        return layer;
    }

    static void requireLayer(JsonValue p, List<String> problems) {
        if (p.getString("layer", null) == null) {
            problems.add("needs \"layer\"");
        }
    }

    /** Painters by asset, kept while the assets do not reload. */
    abstract static class Cached implements Step {
        private final ObjectMap<String, TerrainPainter> painters = new ObjectMap<>();
        private int generation = Integer.MIN_VALUE;

        TerrainPainter painter(Assets assets, String id, String extra) {
            if (assets.generation() != generation) {
                generation = assets.generation();
                painters.clear();
            }
            TerrainPainter p = painters.get(id + "#" + extra);
            if (p == null) {
                p = load(assets, id, extra);
                painters.put(id + "#" + extra, p);
            }
            return p;
        }

        abstract TerrainPainter load(Assets assets, String id, String extra);

        void paint(GenContext c, TerrainPainter painter, int[] terrainOfKind) {
            IntGrid g = c.grid();
            int[] cells = g.cells();
            int[] terrain = new int[cells.length];
            for (int i = 0; i < cells.length; i++) {
                int k = cells[i];
                terrain[i] = k >= 0 && k < terrainOfKind.length ? terrainOfKind[k] : 0;
            }
            int[] out = new int[cells.length];
            painter.paint(terrain, g.width(), g.height(), c.params().getInt("firstgid", 1), out, c.rng());
            TileLayers.Layer layer = layer(c);
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    int gid = out[y * g.width() + x];
                    if (gid != 0) {
                        layer.set(x, y, gid);
                    }
                }
            }
        }
    }

    static final class WangPaint extends Cached {
        @Override
        TerrainPainter load(Assets assets, String id, String set) {
            if (!assets.contains(id)) {
                throw new IllegalArgumentException("the manifest has no text asset \"" + id + "\" (the tileset's TSX)");
            }
            return TerrainPainter.fromWangSet(assets.get(id, String.class), set, assets.path(id));
        }

        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            TerrainPainter painter = painter(c.assets(), p.getString("tileset"), p.getString("wangSet"));
            int[] terrainOfKind = new int[c.kinds().size()];
            for (JsonValue e = p.get("terrains").child; e != null; e = e.next) {
                int t = painter.terrain(e.asString());
                if (t == 0) {
                    throw new IllegalArgumentException(c.stepName() + ": the Wang set has no colour \"" + e.asString()
                            + "\"; colours: " + java.util.Arrays.toString(painter.terrains()));
                }
                terrainOfKind[c.kinds().id(e.name)] = t;
            }
            paint(c, painter, terrainOfKind);
        }

        @Override
        public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
            requireLayer(p, problems);
            if (p.getString("tileset", null) == null || p.getString("wangSet", null) == null) {
                problems.add("needs \"tileset\" (a text asset: the TSX) and \"wangSet\"");
            }
            JsonValue t = p.get("terrains");
            if (t == null || !t.isObject()) {
                problems.add("needs \"terrains\": {kind: Wang colour name}");
                return;
            }
            for (JsonValue e = t.child; e != null; e = e.next) {
                if (!kinds.has(e.name)) {
                    problems.add("terrains." + e.name + ": unknown cell kind; kinds: " + kinds.names());
                }
            }
        }
    }

    static final class TablePaint extends Cached {
        @Override
        TerrainPainter load(Assets assets, String id, String unused) {
            if (!assets.contains(id)) {
                throw new IllegalArgumentException("the manifest has no JSON asset \"" + id + "\" (a bitmask table)");
            }
            return TerrainPainter.fromBitmaskTable(assets.get(id, JsonValue.class), assets.path(id));
        }

        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            TerrainPainter painter = painter(c.assets(), p.getString("table"), "");
            int[] terrainOfKind = new int[c.kinds().size()];
            for (String k : p.get("kinds").asStringArray()) {
                terrainOfKind[c.kinds().id(k)] = 1;
            }
            paint(c, painter, terrainOfKind);
        }

        @Override
        public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
            requireLayer(p, problems);
            if (p.getString("table", null) == null) {
                problems.add("needs \"table\" (a bitmask table JSON asset)");
            }
            JsonValue k = p.get("kinds");
            if (k == null || !k.isArray()) {
                problems.add("needs \"kinds\": [cell kinds painted with the table]");
                return;
            }
            for (String name : k.asStringArray()) {
                if (!kinds.has(name)) {
                    problems.add("kinds: unknown cell kind \"" + name + "\"; kinds: " + kinds.names());
                }
            }
        }
    }

    static final class Decorate implements Step {
        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            IntGrid g = c.grid();
            int on = c.kind("on", "floor");
            int nextTo = p.has("nextTo") ? c.kinds().id(p.getString("nextTo")) : -1;
            int[] tiles = p.get("tiles").asIntArray();
            float chance = p.getFloat("chance", 0.1f);
            TileLayers.Layer layer = layer(c);
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    if (g.get(x, y) != on || layer.get(x, y) != 0) {
                        continue;
                    }
                    if (nextTo >= 0 && g.get(x + 1, y) != nextTo && g.get(x - 1, y) != nextTo
                            && g.get(x, y + 1) != nextTo && g.get(x, y - 1) != nextTo) {
                        continue;
                    }
                    if (c.rng().chance(chance)) {
                        layer.set(x, y, tiles[c.rng().nextInt(tiles.length)]);
                    }
                }
            }
        }

        @Override
        public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
            requireLayer(p, problems);
            JsonValue t = p.get("tiles");
            if (t == null || !t.isArray() || t.size == 0) {
                problems.add("needs \"tiles\": [global tile ids]");
            }
            kinds.id(p.getString("on", "floor"));
            if (p.has("nextTo")) {
                kinds.id(p.getString("nextTo"));
            }
        }
    }
}
