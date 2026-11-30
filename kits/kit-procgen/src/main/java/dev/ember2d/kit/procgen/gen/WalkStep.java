package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Drunkard walk (F-040, step {@code walk}):
 * <pre>{"step": "walk", "walkers": 1, "fill": 0.35, "turn": 0.3, "branch": 0.02, "maxWalkers": 8, "width": 1}</pre>
 * The grid starts as {@code wall}; walkers start in the middle and carve {@code floor} ({@code width} wide), turning
 * with chance {@code turn} and splitting with chance {@code branch} each step, until {@code fill} of the inner cells
 * are floor. Walkers stay inside a 1-cell frame. Marks {@code walk_start} where they began.
 */
@PublicApi
public final class WalkStep implements Step {

    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DY = {0, 0, 1, -1};

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int floor = c.kind("floor", "floor");
        int wall = c.kind("wall", "wall");
        RandomXS rng = c.rng();
        int width = p.getInt("width", 1);
        float turn = p.getFloat("turn", 0.3f);
        float branch = p.getFloat("branch", 0.02f);
        int maxWalkers = p.getInt("maxWalkers", 8);
        g.fill(wall);
        int inner = (g.width() - 2) * (g.height() - 2);
        int target = Math.round(inner * p.getFloat("fill", 0.35f));
        IntArray walkers = new IntArray();   // x, y, direction per walker
        int sx = g.width() / 2;
        int sy = g.height() / 2;
        g.mark("walk_start", sx, sy);
        for (int i = 0; i < Math.max(1, p.getInt("walkers", 1)); i++) {
            walkers.add(sx);
            walkers.add(sy);
            walkers.add(rng.nextInt(4));
        }
        int carved = 0;
        int steps = 0;
        int limit = inner * 50;
        while (carved < target && steps++ < limit) {
            for (int k = 0; k < walkers.size; k += 3) {
                int x = walkers.get(k);
                int y = walkers.get(k + 1);
                int d = walkers.get(k + 2);
                for (int a = 0; a < width; a++) {
                    for (int b = 0; b < width; b++) {
                        int cx = x + a;
                        int cy = y + b;
                        if (cx > 0 && cy > 0 && cx < g.width() - 1 && cy < g.height() - 1 && g.get(cx, cy) != floor) {
                            g.set(cx, cy, floor);
                            carved++;
                        }
                    }
                }
                if (rng.chance(turn)) {
                    d = rng.nextInt(4);
                }
                int nx = x + DX[d];
                int ny = y + DY[d];
                if (nx < 1 || ny < 1 || nx > g.width() - 1 - width || ny > g.height() - 1 - width) {
                    d = rng.nextInt(4);
                } else {
                    x = nx;
                    y = ny;
                }
                walkers.set(k, x);
                walkers.set(k + 1, y);
                walkers.set(k + 2, d);
                if (walkers.size / 3 < maxWalkers && rng.chance(branch)) {
                    walkers.add(x);
                    walkers.add(y);
                    walkers.add(rng.nextInt(4));
                }
            }
        }
        if (carved < target) {
            throw c.fail("walkers carved " + carved + " of " + target + " cells");
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        kinds.id(p.getString("floor", "floor"));
        kinds.id(p.getString("wall", "wall"));
        float fill = p.getFloat("fill", 0.35f);
        if (fill <= 0f || fill > 0.9f) {
            problems.add("fill: above 0, at most 0.9");
        }
    }
}
