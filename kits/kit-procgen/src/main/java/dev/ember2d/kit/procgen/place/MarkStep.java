package dev.ember2d.kit.procgen.place;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Sets marks by rule (F-040, step {@code marks}):
 * <pre>{"step": "marks", "start": "leftmost", "exit": "farthest", "on": "floor", "ground": false, "reach": "walk"}</pre>
 * Every field other than the parameters names a mark and its rule: {@code leftmost}, {@code rightmost}, {@code top},
 * {@code bottom}, {@code center}, {@code random}, or {@code farthest} (the most moves from the start mark). Cells are
 * of kind {@code on}; with {@code ground} only those with a {@code solid} kind below (platformers). Rules may carry a
 * kind suffix ({@code leftmost_floor}). A mark that is already set (by rooms) is kept unless {@code "force": true}.
 */
@PublicApi
public final class MarkStep implements Step {

    private static final List<String> PARAMS = List.of("step", "on", "ground", "solid", "reach", "force");
    private static final List<String> RULES = List.of("leftmost", "rightmost", "top", "bottom", "center", "random",
            "farthest");

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int on = c.kind("on", "floor");
        boolean ground = p.getBoolean("ground", false);
        boolean[] solid = Placement.kinds(c, p, "solid", "wall");
        for (JsonValue f = p.child; f != null; f = f.next) {
            if (PARAMS.contains(f.name)) {
                continue;
            }
            if (g.mark(f.name) != null && !p.getBoolean("force", false)) {
                continue;
            }
            String rule = f.asString();
            int us = rule.indexOf('_');
            if (us > 0) {
                rule = rule.substring(0, us);
            }
            int[] dist = null;
            if (rule.equals("farthest")) {
                if (g.mark("start") == null) {
                    throw c.fail("\"farthest\" needs a start mark first");
                }
                dist = new int[g.width() * g.height()];
                c.reachability(p.getString("reach", "walk")).distances(g, c.kinds(), g.mark("start").x,
                        g.mark("start").y, dist);
            }
            int best = -1;
            long bestScore = Long.MIN_VALUE;
            int seen = 0;
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    if (g.get(x, y) != on || (ground && !Placement.solidAt(g, solid, x, y - 1))) {
                        continue;
                    }
                    long score;
                    switch (rule) {
                        case "leftmost" -> score = -(long) x * 4096 - y;
                        case "rightmost" -> score = (long) x * 4096 - y;
                        case "top" -> score = (long) y * 4096 - x;
                        case "bottom" -> score = -(long) y * 4096 - x;
                        case "center" -> score = -(Math.abs(x - g.width() / 2) + Math.abs(y - g.height() / 2));
                        case "farthest" -> score = dist[y * g.width() + x];
                        default -> {
                            seen++;   // random: reservoir sampling
                            score = c.rng().nextInt(seen) == 0 ? Long.MAX_VALUE - seen : Long.MIN_VALUE;
                            if (score == Long.MIN_VALUE) {
                                continue;
                            }
                            best = y * g.width() + x;
                            continue;
                        }
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        best = y * g.width() + x;
                    }
                }
            }
            if (best < 0 || (rule.equals("farthest") && bestScore < 0)) {
                throw c.fail("no cell for mark " + f.name + " (" + f.asString() + ")");
            }
            g.mark(f.name, best % g.width(), best / g.width());
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        kinds.id(p.getString("on", "floor"));
        for (JsonValue f = p.child; f != null; f = f.next) {
            if (PARAMS.contains(f.name)) {
                continue;
            }
            String rule = f.isString() ? f.asString() : "";
            int us = rule.indexOf('_');
            if (!RULES.contains(us > 0 ? rule.substring(0, us) : rule)) {
                problems.add(f.name + ": a rule, one of " + RULES);
            }
        }
    }
}
