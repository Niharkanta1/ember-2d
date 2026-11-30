package dev.ember2d.kit.procgen.check;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Checks a level is playable (F-040, step {@code check}); a failed check rejects the attempt:
 * <pre>{"step": "check", "reach": "walk", "minPath": 40, "marks": ["exit", "key"], "rooms": ["treasure"],
 *  "objects": true, "solid": ["wall"]}</pre>
 * From the {@code start} mark, with the named reachability: every listed mark reachable, at least one cell of each
 * region with a listed tag reachable, the exit at least {@code minPath} moves away; with {@code objects}, every placed
 * object (not on the markers layer) stands on a reachable cell that is not of a {@code solid} kind.
 */
@PublicApi
public final class CheckStep implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        GridPoint2 start = g.mark("start");
        if (start == null) {
            throw c.fail("no start mark");
        }
        Reachability reach = c.reachability(p.getString("reach", "walk"));
        int[] d = new int[g.width() * g.height()];
        reach.distances(g, c.kinds(), start.x, start.y, d);
        String[] marks = p.has("marks") ? p.get("marks").asStringArray() : new String[] {"exit"};
        for (String m : marks) {
            GridPoint2 at = g.mark(m);
            if (at == null) {
                throw c.fail("no " + m + " mark");
            }
            if (d[at.y * g.width() + at.x] < 0) {
                throw c.fail(m + " cannot be reached from the start");
            }
        }
        GridPoint2 exit = g.mark("exit");
        int minPath = p.getInt("minPath", 0);
        if (exit != null && d[exit.y * g.width() + exit.x] < minPath) {
            throw c.fail("the exit is " + d[exit.y * g.width() + exit.x] + " moves away, under " + minPath);
        }
        if (p.has("rooms")) {
            for (String tag : p.get("rooms").asStringArray()) {
                boolean found = false;
                boolean reached = false;
                for (IntGrid.Region r : g.regions()) {
                    if (!r.tag.equals(tag)) {
                        continue;
                    }
                    found = true;
                    for (int y = r.y; y < r.y + r.height && !reached; y++) {
                        for (int x = r.x; x < r.x + r.width && !reached; x++) {
                            reached = g.inside(x, y) && d[y * g.width() + x] >= 0;
                        }
                    }
                }
                if (!found || !reached) {
                    throw c.fail("no reachable \"" + tag + "\" room");
                }
            }
        }
        if (p.getBoolean("objects", false)) {
            boolean[] solid = new boolean[c.kinds().size()];
            String[] names = p.has("solid") ? p.get("solid").asStringArray() : new String[] {"wall"};
            for (String s : names) {
                if (c.kinds().has(s)) {
                    solid[c.kinds().id(s)] = true;
                }
            }
            for (PlacedObjects.PlacedObject o : c.objects().all()) {
                if ("markers".equals(o.layer)) {
                    continue;
                }
                int x = (int) Math.floor(o.x);
                int y = (int) Math.floor(o.y);
                int kind = g.get(x, y);
                if (kind < 0 || solid[kind]) {
                    throw c.fail(o.type + " at " + x + "," + y + " is inside a wall");
                }
                if (d[y * g.width() + x] < 0) {
                    throw c.fail(o.type + " at " + x + "," + y + " cannot be reached");
                }
            }
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        if (p.has("solid")) {
            for (String s : p.get("solid").asStringArray()) {
                kinds.id(s);
            }
        }
        if (p.getInt("minPath", 0) < 0) {
            problems.add("minPath: must be >= 0");
        }
    }
}
