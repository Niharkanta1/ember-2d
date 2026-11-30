package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.utils.IntIntMap;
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
 * Wave function collapse from a sample (F-040, step {@code wfc}), into a tile layer and the grid's kinds:
 * <pre>{"step": "wfc", "sample": "map.town_sample", "layer": "ground", "out": "ground", "backtracks": 200}</pre>
 * {@code sample} is a map asset (its tile layer {@code layer}; a tile's kind is its {@code kind} property, else
 * {@code wall} when {@code solid}, else {@code floor}) or an inline object:
 * <pre>{"rows": ["~~..", "~...", "...#"], "tiles": {"~": 7, ".": 1, "#": 3}, "kinds": {"~": "water", "#": "wall"}}</pre>
 * (rows top first; characters without a kind are floor). The output fills the whole grid; a level whose collapse
 * fails every backtrack rejects the attempt. Learned rules are kept while the assets do not reload.
 */
@PublicApi
public final class WfcStep implements Step {

    private WaveCollapse model;
    private IntIntMap kindOfTile;
    private String learnedFrom;
    private int generation = Integer.MIN_VALUE;

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        learn(c, p);
        IntGrid g = c.grid();
        int[] out = new int[g.width() * g.height()];
        if (!model.generate(g.width(), g.height(), c.rng(), p.getInt("backtracks", 200), out)) {
            throw c.fail("the collapse hit a contradiction after every backtrack");
        }
        TileLayers.Layer layer = c.layers().layer(p.getString("out", "ground"));
        JsonValue props = p.get("properties");
        if (props != null) {
            for (JsonValue e = props.child; e != null; e = e.next) {
                layer.properties.put(e.name, e.asString());
            }
        }
        int floor = c.kinds().find("floor");
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                int gid = out[y * g.width() + x];
                layer.set(x, y, gid);
                g.set(x, y, kindOfTile.get(gid, Math.max(0, floor)));
            }
        }
    }

    private void learn(GenContext c, JsonValue p) {
        JsonValue sample = p.get("sample");
        String key = sample.isString() ? sample.asString() : sample.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json);
        if (model != null && key.equals(learnedFrom) && generation == c.assets().generation()) {
            return;
        }
        CellKinds kinds = c.kinds();
        kindOfTile = new IntIntMap();
        int[] cells;
        int w;
        int h;
        if (sample.isString()) {
            TiledMap map = c.assets().get(sample.asString(), TiledMap.class);
            MapLayer named = map.getLayers().get(p.getString("layer", "ground"));
            if (!(named instanceof TiledMapTileLayer layer)) {
                throw new IllegalArgumentException(c.stepName() + ": the sample has no tile layer \""
                        + p.getString("layer", "ground") + "\"");
            }
            w = layer.getWidth();
            h = layer.getHeight();
            cells = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    TiledMapTileLayer.Cell cell = layer.getCell(x, y);
                    TiledMapTile tile = cell == null ? null : cell.getTile();
                    if (tile == null) {
                        continue;
                    }
                    cells[y * w + x] = tile.getId();
                    Object kind = tile.getProperties().get("kind");
                    String name = kind != null ? kind.toString()
                            : Boolean.TRUE.equals(tile.getProperties().get("solid")) ? "wall" : "floor";
                    if (kinds.has(name)) {
                        kindOfTile.put(tile.getId(), kinds.id(name));
                    }
                }
            }
        } else {
            String[] rows = sample.get("rows").asStringArray();
            h = rows.length;
            w = rows[0].length();
            ObjectMap<Character, Integer> gid = new ObjectMap<>();
            for (JsonValue e = sample.get("tiles").child; e != null; e = e.next) {
                gid.put(e.name.charAt(0), e.asInt());
            }
            JsonValue kindMap = sample.get("kinds");
            if (kindMap != null) {
                for (JsonValue e = kindMap.child; e != null; e = e.next) {
                    kindOfTile.put(gid.get(e.name.charAt(0), 0), kinds.id(e.asString()));
                }
            }
            cells = new int[w * h];
            for (int row = 0; row < h; row++) {
                for (int x = 0; x < w; x++) {
                    cells[(h - 1 - row) * w + x] = gid.get(rows[row].charAt(x), 0);
                }
            }
        }
        model = new WaveCollapse(cells, w, h);
        learnedFrom = key;
        generation = c.assets().generation();
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        JsonValue sample = p.get("sample");
        if (sample == null || !(sample.isString() || sample.isObject())) {
            problems.add("needs \"sample\": a map asset ID or {\"rows\", \"tiles\", \"kinds\"}");
            return;
        }
        if (sample.isObject()) {
            JsonValue rows = sample.get("rows");
            if (rows == null || !rows.isArray() || rows.size == 0 || sample.get("tiles") == null) {
                problems.add("sample: needs \"rows\" and \"tiles\"");
                return;
            }
            int w = rows.child.asString().length();
            for (JsonValue r = rows.child; r != null; r = r.next) {
                if (r.asString().length() != w) {
                    problems.add("sample.rows: all rows must be " + w + " long");
                    break;
                }
            }
            JsonValue k = sample.get("kinds");
            if (k != null) {
                for (JsonValue e = k.child; e != null; e = e.next) {
                    if (!kinds.has(e.asString())) {
                        problems.add("sample.kinds." + e.name + ": unknown cell kind; kinds: " + kinds.names());
                    }
                }
            }
        }
    }
}
