package dev.ember2d.kit.procgen.place;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.grid.IntGrid;

/** Helpers for the marking and placing steps (F-040). */
final class Placement {

    private Placement() {
    }

    /** The kinds named in a list parameter (default one name) as flags by kind id. */
    static boolean[] kinds(GenContext c, JsonValue p, String param, String defaultName) {
        boolean[] out = new boolean[c.kinds().size()];
        String[] names = p.has(param) ? p.get(param).asStringArray() : new String[] {defaultName};
        for (String n : names) {
            if (c.kinds().has(n)) {
                out[c.kinds().id(n)] = true;
            }
        }
        return out;
    }

    static boolean solidAt(IntGrid g, boolean[] solid, int x, int y) {
        int k = g.get(x, y);
        return k >= 0 && k < solid.length && solid[k];
    }

    /** Whether nothing solid lies on the grid line between two cells (Bresenham, ends excluded). */
    static boolean clear(IntGrid g, boolean[] solid, int x0, int y0, int x1, int y1) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int x = x0;
        int y = y0;
        while (x != x1 || y != y1) {
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y += sy;
            }
            if ((x != x1 || y != y1) && solidAt(g, solid, x, y)) {
                return false;
            }
        }
        return true;
    }
}
