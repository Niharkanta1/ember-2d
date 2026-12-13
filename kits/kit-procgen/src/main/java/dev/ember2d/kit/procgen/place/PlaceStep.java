package dev.ember2d.kit.procgen.place;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Places content by rules (F-040, step {@code place}); the objects become Tiled objects with the prefab as class:
 * <pre>{"step": "place", "reach": "walk", "rules": [
 *   {"prefab": "bat", "density": 0.6, "perDepth": 0.2, "on": "floor", "minFromStart": 12, "minApart": 3},
 *   {"prefab": "chest", "count": [1, 2], "at": "dead_end", "path": "off", "required": true},
 *   {"prefab": "torch", "density": 0.3, "nextTo": "wall", "layer": "lights", "properties": {"radius": 4}},
 *   {"prefab": "crate", "count": 3, "at": "ground", "anchor": "bottom", "room": "treasure", "hidden": true}]}</pre>
 * <ul>
 *   <li>How many: {@code count} (a number or [min, max]) or {@code density} per 100 eligible cells, plus
 *       {@code perDepth} times {@code GenParams.depth}; with {@code required}, fewer than the minimum rejects the
 *       attempt.</li>
 *   <li>Where: cells of kind {@code on} (default floor); {@code at}: {@code any}, {@code ground} (a {@code solid}
 *       kind below), {@code ceiling} (one above), {@code dead_end} (one open neighbour) or {@code marker:<name>}
 *       (F-077: the cells of the {@code markers} objects of that name or type, whatever their kind; {@code on} is
 *       not checked); {@code nextTo} a kind;
 *       inside a region tagged {@code room}; {@code minFromStart} and {@code maxFromStart} moves from the start
 *       mark; {@code path} {@code on} or {@code off} the shortest way from the start to the exit (walk reachability
 *       only); {@code hidden} from the start (no straight line of sight); {@code minApart} cells from the rule's
 *       other objects; one object per cell.</li>
 *   <li>The object: at the cell's middle ({@code anchor} {@code bottom}: its bottom edge), on {@code layer}, with
 *       {@code properties}.</li>
 * </ul>
 */
@PublicApi
public final class PlaceStep implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int w = g.width();
        int n = w * g.height();
        boolean[] solid = Placement.kinds(c, p, "solid", "wall");
        GridPoint2 start = g.mark("start");
        int[] dist = null;
        boolean[] path = null;
        if (start != null) {
            dist = new int[n];
            String reach = p.getString("reach", "walk");
            c.reachability(reach).distances(g, c.kinds(), start.x, start.y, dist);
            GridPoint2 exit = g.mark("exit");
            if (exit != null && "walk".equals(reach) && dist[exit.y * w + exit.x] >= 0) {
                path = new boolean[n];
                int i = exit.y * w + exit.x;
                path[i] = true;
                while (dist[i] > 0) {
                    int x = i % w;
                    int y = i / w;
                    int next = -1;
                    for (int k = 0; k < 4 && next < 0; k++) {
                        int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
                        int ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                        if (g.inside(nx, ny) && dist[ny * w + nx] == dist[i] - 1) {
                            next = ny * w + nx;
                        }
                    }
                    i = next;
                    path[i] = true;
                }
            }
        }
        boolean[] taken = new boolean[n];
        boolean[] takenByObjects = new boolean[n];   // F-077: without markers, for marker: rules
        for (PlacedObjects.PlacedObject o : c.objects().all()) {
            int x = (int) Math.floor(o.x);
            int y = (int) Math.floor(o.y);
            if (g.inside(x, y)) {
                taken[y * w + x] = true;
                if (!MapBuilder.MARKERS.equals(o.layer)) {
                    takenByObjects[y * w + x] = true;
                }
            }
        }
        int ruleIndex = 0;
        for (JsonValue rule = p.get("rules").child; rule != null; rule = rule.next, ruleIndex++) {
            place(c, rule, ruleIndex, solid, start, dist, path, taken, takenByObjects);
        }
    }

    /** The cells of the markers of a name or type (F-077). */
    private static boolean[] markerCells(GenContext c, String name) {
        IntGrid g = c.grid();
        boolean[] cells = new boolean[g.width() * g.height()];
        for (PlacedObjects.PlacedObject o : c.objects().all()) {
            if (MapBuilder.MARKERS.equals(o.layer) && (name.equals(o.type) || name.equals(o.name))) {
                int x = (int) Math.floor(o.x);
                int y = (int) Math.floor(o.y);
                if (g.inside(x, y)) {
                    cells[y * g.width() + x] = true;
                }
            }
        }
        return cells;
    }

    private void place(GenContext c, JsonValue r, int ruleIndex, boolean[] solid, GridPoint2 start, int[] dist,
            boolean[] path, boolean[] taken, boolean[] takenByObjects) {
        IntGrid g = c.grid();
        int w = g.width();
        RandomXS rng = c.rng();
        int on = c.kinds().id(r.getString("on", "floor"));
        String at = r.getString("at", "any");
        int nextTo = r.has("nextTo") ? c.kinds().id(r.getString("nextTo")) : -1;
        String room = r.getString("room", null);
        int minFrom = r.getInt("minFromStart", 0);
        int maxFrom = r.getInt("maxFromStart", Integer.MAX_VALUE);
        String onPath = r.getString("path", null);
        boolean hidden = r.getBoolean("hidden", false);
        boolean[] markers = at.startsWith("marker:") ? markerCells(c, at.substring("marker:".length())) : null;
        boolean[] blocked = markers == null ? taken : takenByObjects;
        IntArray cells = new IntArray();
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (markers != null ? !markers[i] || blocked[i] : g.get(x, y) != on || taken[i]) {
                    continue;
                }
                if (at.equals("ground") && !Placement.solidAt(g, solid, x, y - 1)
                        || at.equals("ceiling") && !Placement.solidAt(g, solid, x, y + 1)
                        || at.equals("dead_end") && openNeighbours(g, solid, x, y) != 1) {
                    continue;
                }
                if (nextTo >= 0 && g.get(x + 1, y) != nextTo && g.get(x - 1, y) != nextTo && g.get(x, y + 1) != nextTo
                        && g.get(x, y - 1) != nextTo) {
                    continue;
                }
                if (room != null && !inRegion(g, room, x, y)) {
                    continue;
                }
                if (dist != null && (minFrom > 0 || maxFrom < Integer.MAX_VALUE)
                        && (dist[i] < minFrom || dist[i] > maxFrom)) {
                    continue;
                }
                if (dist != null && dist[i] < 0) {
                    continue;   // never where the player cannot get
                }
                if (path != null && onPath != null && path[i] != onPath.equals("on")) {
                    continue;
                }
                if (hidden && start != null && Placement.clear(g, solid, start.x, start.y, x, y)) {
                    continue;
                }
                cells.add(i);
            }
        }
        int min;
        int max;
        JsonValue count = r.get("count");
        if (count != null) {
            min = count.isArray() ? count.getInt(0) : count.asInt();
            max = count.isArray() ? count.getInt(1) : min;
        } else {
            min = Math.round(cells.size * r.getFloat("density", 0f) / 100f);
            max = min;
        }
        int extra = Math.round(r.getFloat("perDepth", 0f) * c.gen().depth);
        int want = rng.range(min, Math.max(min, max)) + extra;
        int minApart = r.getInt("minApart", 0);
        IntArray placed = new IntArray();
        for (int k = cells.size - 1; k > 0; k--) {   // shuffle
            int j = rng.nextInt(k + 1);
            int t = cells.get(k);
            cells.set(k, cells.get(j));
            cells.set(j, t);
        }
        for (int k = 0; k < cells.size && placed.size < want; k++) {
            int i = cells.get(k);
            int x = i % w;
            int y = i / w;
            boolean near = false;
            for (int q = 0; q < placed.size && !near; q++) {
                int o = placed.get(q);
                near = Math.max(Math.abs(o % w - x), Math.abs(o / w - y)) < minApart;
            }
            if (near || blocked[i]) {
                continue;
            }
            taken[i] = true;
            takenByObjects[i] = true;
            placed.add(i);
            PlacedObjects.PlacedObject o = c.objects().add(r.getString("prefab"), x + 0.5f,
                    "bottom".equals(r.getString("anchor", "center")) ? y : y + 0.5f);
            if (r.has("layer")) {
                o.layer = r.getString("layer");
            }
            JsonValue props = r.get("properties");
            if (props != null) {
                for (JsonValue e = props.child; e != null; e = e.next) {
                    o.properties.put(e.name, e.isNumber() ? (Object) e.asFloat() : e.isBoolean() ? (Object) e.asBoolean()
                            : e.asString());
                }
            }
        }
        if (r.getBoolean("required", false) && placed.size < Math.max(1, min)) {
            throw c.fail("rule " + ruleIndex + " (" + r.getString("prefab") + "): placed " + placed.size + " of "
                    + Math.max(1, min));
        }
    }

    private static int openNeighbours(IntGrid g, boolean[] solid, int x, int y) {
        int n = 0;
        n += Placement.solidAt(g, solid, x + 1, y) || g.get(x + 1, y) < 0 ? 0 : 1;
        n += Placement.solidAt(g, solid, x - 1, y) || g.get(x - 1, y) < 0 ? 0 : 1;
        n += Placement.solidAt(g, solid, x, y + 1) || g.get(x, y + 1) < 0 ? 0 : 1;
        n += Placement.solidAt(g, solid, x, y - 1) || g.get(x, y - 1) < 0 ? 0 : 1;
        return n;
    }

    private static boolean inRegion(IntGrid g, String tag, int x, int y) {
        for (IntGrid.Region r : g.regions()) {
            if (r.tag.equals(tag) && r.contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        JsonValue rules = p.get("rules");
        if (rules == null || !rules.isArray() || rules.size == 0) {
            problems.add("needs \"rules\": [{\"prefab\": ..., ...}]");
            return;
        }
        int i = 0;
        for (JsonValue r = rules.child; r != null; r = r.next, i++) {
            if (r.getString("prefab", null) == null) {
                problems.add("rules[" + i + "]: needs \"prefab\"");
            }
            if (!r.has("count") && !r.has("density")) {
                problems.add("rules[" + i + "]: needs \"count\" or \"density\"");
            }
            if (!kinds.has(r.getString("on", "floor"))) {
                problems.add("rules[" + i + "].on: unknown cell kind; kinds: " + kinds.names());
            }
            if (r.has("nextTo") && !kinds.has(r.getString("nextTo"))) {
                problems.add("rules[" + i + "].nextTo: unknown cell kind; kinds: " + kinds.names());
            }
            String at = r.getString("at", "any");
            if (!List.of("any", "ground", "ceiling", "dead_end").contains(at)
                    && !(at.startsWith("marker:") && at.length() > "marker:".length())) {
                problems.add("rules[" + i + "].at: any, ground, ceiling, dead_end or marker:<name>");
            }
        }
    }
}
