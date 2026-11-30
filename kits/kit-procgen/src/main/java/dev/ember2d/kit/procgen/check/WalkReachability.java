package dev.ember2d.kit.procgen.check;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.Arrays;

/**
 * Walking (F-040): every cell whose kind is not blocking, joined edge to edge; distances by breadth-first search.
 * Registered as {@code walk} with {@code wall} blocking by {@code ProcgenKit}.
 */
@PublicApi
public final class WalkReachability implements Reachability {

    private final String[] blocking;

    /** @param blocking the kinds a walker cannot enter (default {@code wall}) */
    public WalkReachability(String... blocking) {
        this.blocking = blocking.length == 0 ? new String[] {"wall"} : blocking.clone();
    }

    @Override
    public void distances(IntGrid grid, CellKinds kinds, int fromX, int fromY, int[] out) {
        int w = grid.width();
        int n = w * grid.height();
        Arrays.fill(out, 0, n, -1);
        boolean[] blocked = new boolean[kinds.size()];
        for (String b : blocking) {
            int id = kinds.find(b);
            if (id >= 0) {
                blocked[id] = true;
            }
        }
        int[] cells = grid.cells();
        if (!grid.inside(fromX, fromY) || blocked[cells[fromY * w + fromX]]) {
            return;
        }
        int[] queue = new int[n];
        int head = 0;
        int tail = 0;
        queue[tail++] = fromY * w + fromX;
        out[fromY * w + fromX] = 0;
        while (head < tail) {
            int i = queue[head++];
            int x = i % w;
            int y = i / w;
            int d = out[i] + 1;
            for (int k = 0; k < 4; k++) {
                int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
                int ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (!grid.inside(nx, ny)) {
                    continue;
                }
                int j = ny * w + nx;
                int kind = cells[j];
                if (out[j] >= 0 || kind < 0 || kind >= blocked.length || blocked[kind]) {
                    continue;
                }
                out[j] = d;
                queue[tail++] = j;
            }
        }
    }
}
