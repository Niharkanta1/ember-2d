package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.GridRegions;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Cellular caves (F-040, step {@code cave}):
 * <pre>{"step": "cave", "fill": 0.47, "smooth": 5, "minRegion": 40, "connect": true, "tunnel": 2}</pre>
 * Random walls ({@code fill} of the cells, the outer frame always wall), smoothed {@code smooth} times (a cell
 * becomes wall with 5 or more wall neighbours of 8, floor with 3 or fewer); floor pockets under {@code minRegion}
 * cells are filled; then the rest is joined by tunnels {@code tunnel} cells wide ({@code connect}, default true) or
 * only the biggest cave is kept. Kinds {@code floor} and {@code wall} (default names).
 */
@PublicApi
public final class CaveStep implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int floor = c.kind("floor", "floor");
        int wall = c.kind("wall", "wall");
        RandomXS rng = c.rng();
        float fill = p.getFloat("fill", 0.47f);
        int w = g.width();
        int h = g.height();
        int[] cells = g.cells();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean frame = x == 0 || y == 0 || x == w - 1 || y == h - 1;
                cells[y * w + x] = frame || rng.chance(fill) ? wall : floor;
            }
        }
        int[] next = new int[cells.length];
        for (int pass = 0; pass < p.getInt("smooth", 5); pass++) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                        next[i] = wall;
                        continue;
                    }
                    int walls = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            if ((dx != 0 || dy != 0) && cells[(y + dy) * w + x + dx] != floor) {
                                walls++;
                            }
                        }
                    }
                    next[i] = walls >= 5 ? wall : walls <= 3 ? floor : cells[i];
                }
            }
            System.arraycopy(next, 0, cells, 0, cells.length);
        }
        GridRegions regions = new GridRegions();
        int minRegion = p.getInt("minRegion", 40);
        int count = regions.label(g, GridRegions.mask(floor));
        for (int i = 0; i < cells.length; i++) {
            int r = regions.at(i % w, i / w);
            if (r >= 0 && regions.size(r) < minRegion) {
                cells[i] = wall;
            }
        }
        if (count == 0 || regions.label(g, GridRegions.mask(floor)) == 0) {
            throw c.fail("no cave left (fill " + fill + " too high?)");
        }
        if (p.getBoolean("connect", true)) {
            Carve.connect(g, floor, p.getInt("tunnel", 2), regions);
        } else {
            int keep = regions.largest();
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] == floor && regions.at(i % w, i / w) != keep) {
                    cells[i] = wall;
                }
            }
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        kinds.id(p.getString("floor", "floor"));
        kinds.id(p.getString("wall", "wall"));
        float fill = p.getFloat("fill", 0.47f);
        if (fill < 0f || fill > 1f) {
            problems.add("fill: 0 to 1");
        }
    }
}
