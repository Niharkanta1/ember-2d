package dev.ember2d.kit.procgen.gen;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.grid.GridRegions;
import dev.ember2d.kit.procgen.grid.IntGrid;

/** Carving helpers shared by the generators (F-040): corridors and joining regions. */
@PublicApi
public final class Carve {

    private Carve() {
    }

    /**
     * An L-shaped corridor from one cell to another, {@code width} cells wide, horizontal first or vertical first at
     * random; it never touches the grid's outer frame.
     */
    public static void corridor(IntGrid g, int x0, int y0, int x1, int y1, int width, int kind, RandomXS rng) {
        if (rng.nextBoolean()) {
            line(g, x0, y0, x1, y0, width, kind);
            line(g, x1, y0, x1, y1, width, kind);
        } else {
            line(g, x0, y0, x0, y1, width, kind);
            line(g, x0, y1, x1, y1, width, kind);
        }
    }

    /** A straight horizontal or vertical run of cells. */
    public static void line(IntGrid g, int x0, int y0, int x1, int y1, int width, int kind) {
        int dx = Integer.signum(x1 - x0);
        int dy = Integer.signum(y1 - y0);
        int x = x0;
        int y = y0;
        while (true) {
            for (int a = 0; a < width; a++) {
                for (int b = 0; b < width; b++) {
                    int cx = x + a;
                    int cy = y + b;
                    if (cx > 0 && cy > 0 && cx < g.width() - 1 && cy < g.height() - 1) {
                        g.set(cx, cy, kind);
                    }
                }
            }
            if (x == x1 && y == y1) {
                return;
            }
            x += dx;
            y += dy;
        }
    }

    /**
     * Joins every region of {@code floor} cells to the biggest one with tunnels (each the shortest way, found by a
     * breadth-first search from the region), so the floor is one region. Returns how many tunnels were dug.
     */
    public static int connect(IntGrid g, int floor, int width, GridRegions regions) {
        int n = g.width() * g.height();
        int[] parent = new int[n];
        int[] queue = new int[n];
        int dug = 0;
        long mask = GridRegions.mask(floor);
        while (regions.label(g, mask) > 1 && dug < 10_000) {
            int main = regions.largest();
            int other = main == 0 ? 1 : 0;
            java.util.Arrays.fill(parent, -2);
            int head = 0;
            int tail = 0;
            for (int i = 0; i < n; i++) {
                if (regions.at(i % g.width(), i / g.width()) == other) {
                    parent[i] = -1;
                    queue[tail++] = i;
                }
            }
            int found = -1;
            while (head < tail && found < 0) {
                int i = queue[head++];
                int x = i % g.width();
                int y = i / g.width();
                for (int d = 0; d < 4; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                    int ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (nx < 1 || ny < 1 || nx >= g.width() - 1 || ny >= g.height() - 1) {
                        continue;
                    }
                    int j = ny * g.width() + nx;
                    if (parent[j] != -2) {
                        continue;
                    }
                    parent[j] = i;
                    if (regions.at(nx, ny) == main) {
                        found = j;
                        break;
                    }
                    queue[tail++] = j;
                }
            }
            if (found < 0) {
                return dug;   // walled in by the frame: cannot join
            }
            for (int i = parent[found]; i >= 0 && parent[i] != -1; i = parent[i]) {
                int x = i % g.width();
                int y = i / g.width();
                line(g, x, y, x, y, width, floor);
            }
            dug++;
        }
        return dug;
    }
}
