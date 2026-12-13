package dev.ember2d.kit.procgen.graph.internal;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code subgraph} node (F-078): runs another level graph inside regions of the level and merges each result back.
 * <ul>
 *   <li>{@code graph}: the level graph's asset ID; {@code region}: every region with this tag, or {@code rect}
 *   [x, y, w, h] in cells;</li>
 *   <li>the graph runs at the region's size (its declared {@code size} is the least it accepts; a smaller region
 *   fails the attempt), with a seed derived from the node ID and the region's index ({@link #seed}), and with
 *   {@code params} (values or {@code $} references to this graph's parameters);</li>
 *   <li>the result is merged like {@code merge} mode {@code rect}: cell kinds by name (every kind of the subgraph must
 *   be one of this graph's), {@code tiles} {@code b} (every layer of either takes the subgraph's value in the region,
 *   0 where it has no such layer) or {@code keep}, {@code objects} {@code split} (this level's outside the region,
 *   then the subgraph's), {@code a}, {@code b} or {@code both}; the subgraph's objects get the {@code genId}
 *   {@code <node>#<k>/<its genId>}, its marks are named {@code <region or node>#<k>.<mark>}, and its regions are
 *   added with their tags.</li>
 * </ul>
 * Subgraphs may use subgraphs; cycles and chains deeper than {@link #MAX_DEPTH} are rejected when the outer graph
 * loads ({@code LevelGenerator}). The whole region is generated within the node's run (not spread over frames).
 */
public final class SubgraphNode implements Step {

    /** The node type. */
    public static final String TYPE = "subgraph";
    /** The deepest chain of graphs inside graphs. */
    public static final int MAX_DEPTH = 4;

    private static final List<String> FIELDS = List.of("step", "graph", "region", "rect", "params", "tiles",
            "objects");
    private static final List<String> TILES = List.of("b", "keep");
    private static final List<String> OBJECTS = List.of("split", "a", "b", "both");

    private LevelGenerator generator;

    /** The seed of the subgraph in a node's k-th region, for an attempt seed (the same in every run). */
    public static long seed(long attemptSeed, String nodeId, int k) {
        return new RandomXS(attemptSeed).split(nodeId).split("region " + k).nextLong();
    }

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        String graphId = p.getString("graph");
        String tag = p.getString("region", null);
        List<int[]> rects = new ArrayList<>();
        if (tag != null) {
            for (IntGrid.Region r : c.grid().regions()) {
                if (tag.equals(r.tag)) {
                    rects.add(clip(c.grid(), r.x, r.y, r.width, r.height));
                }
            }
        } else {
            JsonValue r = p.get("rect");
            rects.add(clip(c.grid(), r.getInt(0), r.getInt(1), r.getInt(2), r.getInt(3)));
        }
        if (generator == null || generator.assets() != c.assets()) {
            generator = new LevelGenerator(c.assets(), c.steps());
        }
        LevelGraph graph = generator.graph(graphId);
        int[] kindMap = kindMap(graph.kinds(), c.kinds(), c.stepName(), graphId);
        GenParams params = new GenParams();
        params.depth = c.gen().depth;
        params.difficulty = c.gen().difficulty;
        JsonValue values = p.get("params");
        for (JsonValue v = values == null ? null : values.child; v != null; v = v.next) {
            params.values.put(v.name, v.isString() ? v.asString() : v.toJson(com.badlogic.gdx.utils.JsonWriter
                    .OutputType.json));
        }
        String label = tag != null ? tag : c.stepName();
        for (int k = 0; k < rects.size(); k++) {
            int[] r = rects.get(k);
            if (r[2] < graph.width() || r[3] < graph.height()) {
                throw c.fail(label + "#" + k + " is " + r[2] + " x " + r[3] + " cells; the graph \"" + graphId
                        + "\" needs at least " + graph.width() + " x " + graph.height());
            }
            long seed = c.rng().split("region " + k).nextLong();
            GeneratedLevel sub;
            try {
                var job = generator.generateAsync(graph.resized(r[2], r[3]), seed, params, GraphRun.defaults());
                job.finishNow();
                sub = job.result();
            } catch (LevelGenerationException e) {
                throw c.fail("the graph \"" + graphId + "\" made nothing in " + label + "#" + k + ": " + e.reason());
            }
            merge(c, sub, r, kindMap, p, c.stepName() + "#" + k, label + "#" + k);
        }
    }

    /** A rectangle clipped to the grid: {x, y, w, h}. */
    private static int[] clip(IntGrid g, int x, int y, int w, int h) {
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(g.width(), x + w);
        int y1 = Math.min(g.height(), y + h);
        return new int[] {x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0)};
    }

    private static int[] kindMap(CellKinds sub, CellKinds level, String node, String graphId) {
        int[] map = new int[sub.size()];
        for (int i = 0; i < map.length; i++) {
            String name = sub.name(i);
            if (!level.has(name)) {
                throw new IllegalArgumentException(node + ": the graph \"" + graphId + "\" has the cell kind \"" + name
                        + "\", which this graph does not (kinds: " + level.names() + ")");
            }
            map[i] = level.id(name);
        }
        return map;
    }

    /** Merges a subgraph's level into the rectangle r of the level (see the class comment). */
    static void merge(GenContext c, GeneratedLevel sub, int[] r, int[] kindMap, JsonValue p, String owner,
            String markPrefix) {
        IntGrid g = c.grid();
        IntGrid s = sub.grid();
        int rx = r[0];
        int ry = r[1];
        int rw = r[2];
        int rh = r[3];
        for (int y = 0; y < rh; y++) {
            for (int x = 0; x < rw; x++) {
                g.set(rx + x, ry + y, kindMap[s.get(x, y)]);
            }
        }
        if ("b".equals(p.getString("tiles", "b"))) {
            TileLayers layers = c.layers();
            for (TileLayers.Layer sl : sub.layers().all()) {
                if (layers.find(sl.name) == null) {
                    layers.layer(sl.name).properties.putAll(sl.properties);
                }
            }
            for (TileLayers.Layer l : layers.all()) {
                TileLayers.Layer sl = sub.layers().find(l.name);
                for (int y = 0; y < rh; y++) {
                    for (int x = 0; x < rw; x++) {
                        l.set(rx + x, ry + y, sl == null ? 0 : sl.get(x, y));
                    }
                }
            }
        }
        String objects = p.getString("objects", "split");
        Array<PlacedObjects.PlacedObject> all = c.objects().all();
        if ("b".equals(objects)) {
            all.clear();
        } else if ("split".equals(objects)) {
            for (int i = all.size - 1; i >= 0; i--) {
                PlacedObjects.PlacedObject o = all.get(i);
                int ox = (int) Math.floor(o.x);
                int oy = (int) Math.floor(o.y);
                if (ox >= rx && oy >= ry && ox < rx + rw && oy < ry + rh) {
                    all.removeIndex(i);
                }
            }
        }
        if (!"a".equals(objects)) {
            for (PlacedObjects.PlacedObject o : sub.objects().all()) {
                PlacedObjects.PlacedObject copy = c.objects().addCopy(o);
                copy.x += rx;
                copy.y += ry;
                copy.genId = owner + "/" + o.genId;
            }
        }
        for (String m : s.markNames()) {
            GridPoint2 pt = s.mark(m);
            g.mark(markPrefix + "." + m, rx + pt.x, ry + pt.y);
        }
        for (IntGrid.Region reg : s.regions()) {
            g.region(reg.tag, rx + reg.x, ry + reg.y, reg.width, reg.height);
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        for (JsonValue f = p.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(f.name + ": unknown subgraph field (fields: " + FIELDS.subList(1, FIELDS.size()) + ")");
            }
        }
        JsonValue graph = p.get("graph");
        if (graph == null || !graph.isString() || graph.asString().isEmpty()) {
            problems.add("graph: required, a level graph's asset ID");
        }
        JsonValue rect = p.get("rect");
        boolean hasRegion = p.has("region");
        if (hasRegion == (rect != null)) {
            problems.add("region or rect: exactly one (a region tag, or [x, y, width, height] in cells)");
        }
        if (rect != null && (!rect.isArray() || rect.size != 4)) {
            problems.add("rect: [x, y, width, height] in cells");
        } else if (rect != null && (rect.getInt(2) <= 0 || rect.getInt(3) <= 0)) {
            problems.add("rect: width and height must be > 0");
        }
        JsonValue params = p.get("params");
        if (params != null && !params.isObject()) {
            problems.add("params: an object of the graph's parameter values");
        }
        if (!TILES.contains(p.getString("tiles", "b"))) {
            problems.add("tiles: one of " + TILES);
        }
        if (!OBJECTS.contains(p.getString("objects", "split"))) {
            problems.add("objects: one of " + OBJECTS);
        }
    }
}
