package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The {@code regions} step (F-078): marks out rectangles of the level as tagged regions, for {@code subgraph} nodes
 * (a town, a forest) and {@code merge} mode {@code region}. Cells are not changed.
 * <ul>
 *   <li>{@code tag} (required), {@code size} [w, h] in cells (required), {@code count} n or [min, max] (default 1);</li>
 *   <li>{@code on}: kinds that at least {@code coverage} (default 0.8) of the rectangle's cells must have (default:
 *   any kind);</li>
 *   <li>{@code gap}: cells kept free between the rectangle and every region already in the level (default 2);
 *   {@code margin}: cells kept free at the level's edges (default 1).</li>
 * </ul>
 * Places as many as {@code count} picks, trying random positions; fewer than the minimum fails the attempt.
 */
public final class RegionsStep implements Step {

    /** Random positions tried per region. */
    static final int TRIES = 300;

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        String tag = p.getString("tag");
        int w = p.get("size").getInt(0);
        int h = p.get("size").getInt(1);
        JsonValue count = p.get("count");
        int min = count == null ? 1 : count.isArray() ? count.getInt(0) : count.asInt();
        int max = count == null ? 1 : count.isArray() ? count.getInt(1) : count.asInt();
        RandomXS rng = c.rng();
        int wanted = rng.range(min, max);
        float coverage = p.getFloat("coverage", 0.8f);
        int gap = p.getInt("gap", 2);
        int margin = p.getInt("margin", 1);
        IntGrid g = c.grid();
        boolean[] on = null;
        JsonValue list = p.get("on");
        if (list != null) {
            on = new boolean[c.kinds().size()];
            for (JsonValue k = list.child; k != null; k = k.next) {
                on[c.kinds().id(k.asString())] = true;
            }
        }
        int xs = g.width() - 2 * margin - w + 1;
        int ys = g.height() - 2 * margin - h + 1;
        if (xs <= 0 || ys <= 0) {
            throw c.fail(tag + ": a " + w + " x " + h + " region does not fit in " + g.width() + " x " + g.height());
        }
        int placed = 0;
        for (int tries = 0; placed < wanted && tries < TRIES * wanted; tries++) {
            int x = margin + rng.nextInt(xs);
            int y = margin + rng.nextInt(ys);
            if (fits(g, on, x, y, w, h, coverage, gap)) {
                g.region(tag, x, y, w, h);
                placed++;
            }
        }
        if (placed < min) {
            throw c.fail(tag + ": placed " + placed + " of at least " + min + " regions of " + w + " x " + h);
        }
    }

    private static boolean fits(IntGrid g, boolean[] on, int x, int y, int w, int h, float coverage, int gap) {
        for (IntGrid.Region r : g.regions()) {
            if (x < r.x + r.width + gap && r.x < x + w + gap && y < r.y + r.height + gap && r.y < y + h + gap) {
                return false;
            }
        }
        if (on == null) {
            return true;
        }
        int good = 0;
        for (int cy = y; cy < y + h; cy++) {
            for (int cx = x; cx < x + w; cx++) {
                good += on[g.get(cx, cy)] ? 1 : 0;
            }
        }
        return good >= coverage * w * h;
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        if (p.getString("tag", null) == null) {
            problems.add("tag: required, the regions' tag");
        }
        JsonValue size = p.get("size");
        if (size == null || !size.isArray() || size.size != 2 || size.getInt(0) < 1 || size.getInt(1) < 1) {
            problems.add("size: required, [width, height] in cells, each at least 1");
        }
        JsonValue count = p.get("count");
        if (count != null && (count.isArray() ? count.size != 2 || count.getInt(0) < 0
                || count.getInt(1) < count.getInt(0) : !count.isNumber() || count.asInt() < 0)) {
            problems.add("count: n or [min, max] with 0 <= min <= max");
        }
        JsonValue on = p.get("on");
        if (on != null) {
            if (!on.isArray()) {
                problems.add("on: a list of cell kind names");
            } else {
                for (JsonValue k = on.child; k != null; k = k.next) {
                    if (!k.isString() || !kinds.has(k.asString())) {
                        problems.add("on: unknown cell kind \"" + k + "\"; kinds: " + kinds.names());
                    }
                }
            }
        }
        float coverage = p.getFloat("coverage", 0.8f);
        if (coverage < 0f || coverage > 1f) {
            problems.add("coverage: 0 to 1");
        }
    }
}
