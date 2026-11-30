package dev.ember2d.kit.platformer;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.check.Reachability;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.Arrays;

/**
 * Where a platformer hero can get (F-040, for generated stages): an approximation of the jump arc on the level grid.
 * The hero stands on a cell that is not solid with a solid or platform cell below; from there it walks to a standing
 * cell beside it, steps off an edge and falls straight down, or jumps to a standing cell up to {@link #jumpHeight}
 * cells higher and {@link #jumpDistance} cells across (further when landing lower), when the arc's cells are clear:
 * straight up to the higher of the two heights, across at that height, then down. Platforms (one-way) are passed
 * through from below. Register it for checks and placement: {@code steps.reach("jump", new JumpReachability(...))}.
 */
@PublicApi
public final class JumpReachability implements Reachability {

    private final int jumpHeight;
    private final int jumpDistance;
    private final String[] solid;
    private final String[] platforms;

    /**
     * @param jumpHeight cells the hero can rise
     * @param jumpDistance cells it can cross on a level jump
     * @param solid kinds it cannot pass (default {@code wall})
     * @param platforms kinds it can stand on and jump through (none by default)
     */
    public JumpReachability(int jumpHeight, int jumpDistance, String[] solid, String[] platforms) {
        if (jumpHeight < 0 || jumpDistance < 1) {
            throw new IllegalArgumentException("jumpHeight >= 0 and jumpDistance >= 1 (were " + jumpHeight + ", "
                    + jumpDistance + ")");
        }
        this.jumpHeight = jumpHeight;
        this.jumpDistance = jumpDistance;
        this.solid = solid == null || solid.length == 0 ? new String[] {"wall"} : solid.clone();
        this.platforms = platforms == null ? new String[0] : platforms.clone();
    }

    /** From a body's tuning: jump apex {@code v^2 / 2g} and a level jump's reach {@code maxSpeed * 2v / g}, in cells. */
    public static JumpReachability fromBody(PlatformerBody body, float cellSize, String[] solid, String[] platforms) {
        float apex = body.jumpSpeed * body.jumpSpeed / (2f * body.gravity);
        float reach = body.maxSpeed * 2f * body.jumpSpeed / body.gravity;
        return new JumpReachability((int) Math.floor(apex / cellSize), Math.max(1, (int) Math.floor(reach / cellSize)),
                solid, platforms);
    }

    public int jumpHeight() {
        return jumpHeight;
    }

    public int jumpDistance() {
        return jumpDistance;
    }

    @Override
    public void distances(IntGrid grid, CellKinds kinds, int fromX, int fromY, int[] out) {
        int w = grid.width();
        int h = grid.height();
        int n = w * h;
        Arrays.fill(out, 0, n, -1);
        boolean[] isSolid = flags(kinds, solid);
        boolean[] isPlatform = flags(kinds, platforms);
        int[] cells = grid.cells();
        int sx = fromX;
        int sy = fall(cells, w, isSolid, isPlatform, fromX, fromY);
        if (sy < 0) {
            return;
        }
        int[] queue = new int[n];
        int head = 0;
        int tail = 0;
        out[sy * w + sx] = 0;
        queue[tail++] = sy * w + sx;
        while (head < tail) {
            int i = queue[head++];
            int x = i % w;
            int y = i / w;
            int d = out[i] + 1;
            for (int dir = -1; dir <= 1; dir += 2) {   // walk, or step off and fall
                int nx = x + dir;
                if (nx < 0 || nx >= w || blocked(cells, w, isSolid, nx, y)) {
                    continue;
                }
                int land = fall(cells, w, isSolid, isPlatform, nx, y);
                if (land >= 0 && out[land * w + nx] < 0) {
                    out[land * w + nx] = d;
                    queue[tail++] = land * w + nx;
                }
            }
            for (int ty = Math.max(0, y - jumpHeight); ty <= Math.min(h - 1, y + jumpHeight); ty++) {
                int reach = jumpDistance + Math.max(0, (y - ty) / 2);
                for (int tx = Math.max(0, x - reach); tx <= Math.min(w - 1, x + reach); tx++) {
                    int j = ty * w + tx;
                    if (out[j] >= 0 || !standable(cells, w, isSolid, isPlatform, tx, ty)) {
                        continue;
                    }
                    if (arcClear(cells, w, h, isSolid, x, y, tx, ty)) {
                        out[j] = d;
                        queue[tail++] = j;
                    }
                }
            }
        }
        // a cell in the air counts as reached when a reached standing cell lies at most jumpHeight below it
        int[] ground = out.clone();
        for (int i = 0; i < n; i++) {
            if (out[i] >= 0 || blocked(cells, w, isSolid, i % w, i / w)) {
                continue;
            }
            for (int below = i - w, k = 1; below >= 0 && k <= jumpHeight; below -= w, k++) {
                if (blocked(cells, w, isSolid, below % w, below / w)) {
                    break;
                }
                if (ground[below] >= 0) {
                    out[i] = ground[below] + 1;
                    break;
                }
            }
        }
    }

    private static boolean[] flags(CellKinds kinds, String[] names) {
        boolean[] out = new boolean[kinds.size()];
        for (String s : names) {
            int id = kinds.find(s);
            if (id >= 0) {
                out[id] = true;
            }
        }
        return out;
    }

    private static boolean blocked(int[] cells, int w, boolean[] solid, int x, int y) {
        if (y < 0 || x < 0 || x >= w || y >= cells.length / w) {
            return true;
        }
        int k = cells[y * w + x];
        return k >= 0 && k < solid.length && solid[k];
    }

    private static boolean standable(int[] cells, int w, boolean[] solid, boolean[] platform, int x, int y) {
        if (blocked(cells, w, solid, x, y) || y == 0) {
            return false;
        }
        int below = cells[(y - 1) * w + x];
        return below >= 0 && (below < solid.length && solid[below] || below < platform.length && platform[below]);
    }

    /** Falls from (x, y) to the first standing cell; -1 if it falls out of the grid. */
    private static int fall(int[] cells, int w, boolean[] solid, boolean[] platform, int x, int y) {
        for (int yy = y; yy >= 0; yy--) {
            if (blocked(cells, w, solid, x, yy)) {
                return -1;
            }
            if (standable(cells, w, solid, platform, x, yy)) {
                return yy;
            }
        }
        return -1;
    }

    /** Up from the start to the higher height (plus one cell of head room when going up), across, then down. */
    private static boolean arcClear(int[] cells, int w, int h, boolean[] solid, int x, int y, int tx, int ty) {
        int apex = Math.min(h - 1, Math.max(y, ty) + (ty > y ? 1 : 0));
        for (int yy = y; yy <= apex; yy++) {
            if (blocked(cells, w, solid, x, yy)) {
                return false;
            }
        }
        int step = tx > x ? 1 : -1;
        for (int xx = x; xx != tx; xx += step) {
            if (blocked(cells, w, solid, xx, apex)) {
                return false;
            }
        }
        for (int yy = apex; yy >= ty; yy--) {
            if (blocked(cells, w, solid, tx, yy)) {
                return false;
            }
        }
        return true;
    }
}
