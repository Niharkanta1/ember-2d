package dev.ember2d.kit.procgen.graph.internal;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The {@code merge} node (F-072): takes input {@code b} into input {@code a} in chosen cells. Registered as a step so
 * its parameters are validated like any step's; the graph evaluator calls {@link #apply} with both inputs.
 *
 * <ul>
 *   <li>{@code mode}: {@code over} (cells where b's kind is not {@code skip}, default the first kind), {@code kinds}
 *   (b's kind in {@code kinds}), {@code rect} ({@code rect: [x, y, w, h]}), {@code region} (a's regions tagged
 *   {@code region});</li>
 *   <li>{@code where}: only cells where a's kind is in this list;</li>
 *   <li>picked cells take b's kind (or {@code as}); {@code tiles}: {@code b} (every layer of either input takes b's
 *   value, 0 where b has no such layer) or {@code keep};</li>
 *   <li>{@code objects}: {@code split} (a's outside picked cells, then b's inside them), {@code a}, {@code b} or
 *   {@code both} (all of a's, then all of b's);</li>
 *   <li>marks: a's, then b's that lie in picked cells replace them; regions: a's then b's; shared values: a's plus
 *   b's keys that a lacks.</li>
 * </ul>
 */
public final class MergeNode implements Step {

    /** The node type. */
    public static final String TYPE = "merge";

    private static final List<String> FIELDS = List.of("step", "mode", "kinds", "rect", "region", "where", "as",
            "skip", "tiles", "objects");
    private static final List<String> MODES = List.of("over", "kinds", "rect", "region");
    private static final List<String> TILES = List.of("b", "keep");
    private static final List<String> OBJECTS = List.of("split", "a", "b", "both");

    @Override
    public void run(GenContext c) {
        throw new IllegalStateException(c.stepName() + ": merge works only in level graphs (it needs inputs a and b)");
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        for (JsonValue f = p.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(f.name + ": unknown merge field (fields: " + FIELDS.subList(1, FIELDS.size()) + ")");
            }
        }
        String mode = p.getString("mode", "over");
        if (!MODES.contains(mode)) {
            problems.add("mode: one of " + MODES + " (was \"" + mode + "\")");
        }
        if ("kinds".equals(mode) && !p.has("kinds")) {
            problems.add("kinds: required for mode kinds, a list of cell kind names");
        }
        if ("rect".equals(mode)) {
            JsonValue r = p.get("rect");
            if (r == null || !r.isArray() || r.size != 4) {
                problems.add("rect: required for mode rect, [x, y, width, height] in cells");
            } else if (r.getInt(2) <= 0 || r.getInt(3) <= 0) {
                problems.add("rect: width and height must be > 0");
            }
        }
        if ("region".equals(mode) && p.getString("region", null) == null) {
            problems.add("region: required for mode region, a region tag");
        }
        kindList(p, "kinds", kinds, problems);
        kindList(p, "where", kinds, problems);
        kindName(p, "as", kinds, problems);
        kindName(p, "skip", kinds, problems);
        if (!TILES.contains(p.getString("tiles", "b"))) {
            problems.add("tiles: one of " + TILES);
        }
        if (!OBJECTS.contains(p.getString("objects", "split"))) {
            problems.add("objects: one of " + OBJECTS);
        }
    }

    private static void kindList(JsonValue p, String field, CellKinds kinds, List<String> problems) {
        JsonValue list = p.get(field);
        if (list == null) {
            return;
        }
        if (!list.isArray()) {
            problems.add(field + ": a list of cell kind names");
            return;
        }
        for (JsonValue k = list.child; k != null; k = k.next) {
            if (!k.isString() || !kinds.names().contains(k.asString())) {
                problems.add(field + ": unknown cell kind \"" + k + "\"; kinds: " + kinds.names());
            }
        }
    }

    private static void kindName(JsonValue p, String field, CellKinds kinds, List<String> problems) {
        JsonValue k = p.get(field);
        if (k != null && (!k.isString() || !kinds.names().contains(k.asString()))) {
            problems.add(field + ": unknown cell kind \"" + k + "\"; kinds: " + kinds.names());
        }
    }

    /**
     * Merges b into a.
     *
     * @param picked scratch, at least width * height cells (reused between calls)
     * @param keptObjects scratch list (reused between calls)
     */
    public static void apply(JsonValue p, CellKinds kinds, IntGrid aGrid, TileLayers aLayers, PlacedObjects aObjects,
            ObjectMap<String, Object> aShared, IntGrid bGrid, TileLayers bLayers, PlacedObjects bObjects,
            ObjectMap<String, Object> bShared, boolean[] picked, Array<PlacedObjects.PlacedObject> keptObjects) {
        int w = aGrid.width();
        int h = aGrid.height();
        String mode = p.getString("mode", "over");
        boolean[] whereKinds = kindSet(p.get("where"), kinds);
        int[] a = aGrid.cells();
        int[] b = bGrid.cells();
        int n = w * h;
        switch (mode) {
            case "kinds": {
                boolean[] set = kindSet(p.get("kinds"), kinds);
                for (int i = 0; i < n; i++) {
                    picked[i] = set[b[i]];
                }
                break;
            }
            case "rect": {
                JsonValue r = p.get("rect");
                int rx = r.getInt(0);
                int ry = r.getInt(1);
                int rw = r.getInt(2);
                int rh = r.getInt(3);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        picked[y * w + x] = x >= rx && y >= ry && x < rx + rw && y < ry + rh;
                    }
                }
                break;
            }
            case "region": {
                String tag = p.getString("region");
                java.util.Arrays.fill(picked, 0, n, false);
                for (IntGrid.Region reg : aGrid.regions()) {
                    if (!tag.equals(reg.tag)) {
                        continue;
                    }
                    for (int y = Math.max(0, reg.y); y < Math.min(h, reg.y + reg.height); y++) {
                        for (int x = Math.max(0, reg.x); x < Math.min(w, reg.x + reg.width); x++) {
                            picked[y * w + x] = true;
                        }
                    }
                }
                break;
            }
            default: {
                int skip = kinds.id(p.getString("skip", kinds.name(0)));
                for (int i = 0; i < n; i++) {
                    picked[i] = b[i] != skip;
                }
            }
        }
        if (whereKinds != null) {
            for (int i = 0; i < n; i++) {
                picked[i] = picked[i] && whereKinds[a[i]];
            }
        }
        // kinds
        String as = p.getString("as", null);
        int asId = as == null ? -1 : kinds.id(as);
        for (int i = 0; i < n; i++) {
            if (picked[i]) {
                a[i] = asId >= 0 ? asId : b[i];
            }
        }
        // tiles
        if ("b".equals(p.getString("tiles", "b"))) {
            for (TileLayers.Layer bl : bLayers.all()) {
                if (aLayers.find(bl.name) == null) {   // layers only b has: added after a's, in b's order
                    aLayers.layer(bl.name).properties.putAll(bl.properties);
                }
            }
            for (TileLayers.Layer al : aLayers.all()) {
                TileLayers.Layer bl = bLayers.find(al.name);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (picked[y * w + x]) {
                            al.set(x, y, bl == null ? 0 : bl.get(x, y));
                        }
                    }
                }
            }
        }
        // objects
        String objects = p.getString("objects", "split");
        keptObjects.clear();
        boolean keepA = !"b".equals(objects);
        boolean takeB = !"a".equals(objects);
        boolean split = "split".equals(objects);
        if (keepA) {
            for (PlacedObjects.PlacedObject o : aObjects.all()) {
                if (!split || !pickedAt(picked, w, h, o.x, o.y)) {
                    keptObjects.add(o);
                }
            }
        }
        aObjects.all().clear();
        aObjects.all().addAll(keptObjects);
        keptObjects.clear();
        if (takeB) {
            for (PlacedObjects.PlacedObject o : bObjects.all()) {
                if (!split || pickedAt(picked, w, h, o.x, o.y)) {
                    aObjects.addCopy(o);
                }
            }
        }
        // marks: b's in picked cells replace a's
        for (String m : bGrid.markNames()) {
            GridPoint2 pt = bGrid.mark(m);
            if (aGrid.inside(pt.x, pt.y) && picked[pt.y * w + pt.x]) {
                aGrid.mark(m, pt.x, pt.y);
            }
        }
        // regions: a's then b's
        for (IntGrid.Region reg : bGrid.regions()) {
            aGrid.region(reg.tag, reg.x, reg.y, reg.width, reg.height);
        }
        // shared: a's plus b's keys that a lacks
        for (ObjectMap.Entry<String, Object> e : bShared.entries()) {
            if (!aShared.containsKey(e.key)) {
                aShared.put(e.key, e.value);
            }
        }
    }

    private static boolean pickedAt(boolean[] picked, int w, int h, float x, float y) {
        int cx = (int) Math.floor(x);
        int cy = (int) Math.floor(y);
        return cx >= 0 && cy >= 0 && cx < w && cy < h && picked[cy * w + cx];
    }

    private static boolean[] kindSet(JsonValue list, CellKinds kinds) {
        if (list == null) {
            return null;
        }
        boolean[] set = new boolean[kinds.names().size()];
        for (JsonValue k = list.child; k != null; k = k.next) {
            set[kinds.id(k.asString())] = true;
        }
        return set;
    }
}
