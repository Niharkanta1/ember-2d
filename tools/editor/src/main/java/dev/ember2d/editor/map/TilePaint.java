package dev.ember2d.editor.map;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * The map canvas's painting rules as pure functions (F-056): which cells a tool touches and how flip bits change.
 * Cells are indices {@code y * width + x}, rows from the top as Tiled stores them. Deterministic: the same input
 * always gives the same cells in the same order.
 */
final class TilePaint {

    /** Tiled's flip and rotation bits. */
    static final int FLIP_H = 0x80000000;
    static final int FLIP_V = 0x40000000;
    static final int FLIP_D = 0x20000000;
    /** The tile id without the flag bits (the top four bits are flags in Tiled). */
    static final int GID_MASK = 0x0FFFFFFF;

    /** Cells with the gids to put there. */
    record Cells(int[] indices, int[] gids) {
    }

    private TilePaint() {
    }

    /** The cells of the rectangle between two corners (any order, inclusive), clipped to {@code x < width, y >= 0}. */
    static int[] rectangle(int x0, int y0, int x1, int y1, int width) {
        int ax = Math.max(0, Math.min(x0, x1));
        int bx = Math.min(width - 1, Math.max(x0, x1));
        int ay = Math.max(0, Math.min(y0, y1));
        int by = Math.max(y0, y1);
        if (ax > bx || ay > by) {
            return new int[0];
        }
        int[] out = new int[(bx - ax + 1) * (by - ay + 1)];
        int n = 0;
        for (int y = ay; y <= by; y++) {
            for (int x = ax; x <= bx; x++) {
                out[n++] = y * width + x;
            }
        }
        return out;
    }

    /**
     * Bucket fill: the cells connected to {@code (x, y)} through their four sides that hold the same gid (flip bits
     * included). Empty when the start is outside the layer.
     */
    static int[] bucket(int[] gids, int width, int height, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return new int[0];
        }
        int target = gids[y * width + x];
        boolean[] seen = new boolean[gids.length];
        int[] out = new int[gids.length];
        int n = 0;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(y * width + x);
        seen[y * width + x] = true;
        while (!queue.isEmpty()) {
            int i = queue.poll();
            out[n++] = i;
            int cx = i % width;
            int cy = i / width;
            int[][] next = {{cx + 1, cy}, {cx - 1, cy}, {cx, cy + 1}, {cx, cy - 1}};
            for (int[] p : next) {
                if (p[0] < 0 || p[1] < 0 || p[0] >= width || p[1] >= height) {
                    continue;
                }
                int k = p[1] * width + p[0];
                if (!seen[k] && gids[k] == target) {
                    seen[k] = true;
                    queue.add(k);
                }
            }
        }
        int[] cells = Arrays.copyOf(out, n);
        Arrays.sort(cells);
        return cells;
    }

    /**
     * The cells a brush covers with its top-left cell at {@code (x, y)}: {@code brush[row][column]}; cells outside
     * the layer are clipped, and 0 cells of the brush are left out (they do not paint), as in Tiled.
     */
    static Cells stamp(int[][] brush, int x, int y, int width, int height) {
        int count = 0;
        for (int[] row : brush) {
            count += row.length;
        }
        int[] idx = new int[count];
        int[] gid = new int[count];
        int n = 0;
        for (int r = 0; r < brush.length; r++) {
            for (int c = 0; c < brush[r].length; c++) {
                int cx = x + c;
                int cy = y + r;
                if (brush[r][c] == 0 || cx < 0 || cy < 0 || cx >= width || cy >= height) {
                    continue;
                }
                idx[n] = cy * width + cx;
                gid[n] = brush[r][c];
                n++;
            }
        }
        return new Cells(Arrays.copyOf(idx, n), Arrays.copyOf(gid, n));
    }

    static int flipH(int gid) {
        return gid == 0 ? 0 : gid ^ FLIP_H;
    }

    static int flipV(int gid) {
        return gid == 0 ? 0 : gid ^ FLIP_V;
    }

    /** Rotates a tile 90° clockwise, with Tiled's table over the H, V and D bits. */
    static int rotate(int gid) {
        if (gid == 0) {
            return 0;
        }
        int mask = ((gid & FLIP_H) != 0 ? 4 : 0) | ((gid & FLIP_V) != 0 ? 2 : 0) | ((gid & FLIP_D) != 0 ? 1 : 0);
        int[] rotateRight = {5, 4, 1, 0, 7, 6, 3, 2};
        int m = rotateRight[mask];
        int flags = ((m & 4) != 0 ? FLIP_H : 0) | ((m & 2) != 0 ? FLIP_V : 0) | ((m & 1) != 0 ? FLIP_D : 0);
        return (gid & ~(FLIP_H | FLIP_V | FLIP_D)) | flags;
    }

    /** The brush mirrored left-right, each tile flipped too. */
    static int[][] flipBrushH(int[][] brush) {
        int[][] out = new int[brush.length][];
        for (int r = 0; r < brush.length; r++) {
            int w = brush[r].length;
            out[r] = new int[w];
            for (int c = 0; c < w; c++) {
                out[r][c] = flipH(brush[r][w - 1 - c]);
            }
        }
        return out;
    }

    /** The brush mirrored top-bottom, each tile flipped too. */
    static int[][] flipBrushV(int[][] brush) {
        int[][] out = new int[brush.length][];
        for (int r = 0; r < brush.length; r++) {
            int[] src = brush[brush.length - 1 - r];
            out[r] = new int[src.length];
            for (int c = 0; c < src.length; c++) {
                out[r][c] = flipV(src[c]);
            }
        }
        return out;
    }

    /** The brush turned 90° clockwise, each tile rotated too. Rows must have the same length. */
    static int[][] rotateBrush(int[][] brush) {
        int rows = brush.length;
        int cols = rows == 0 ? 0 : brush[0].length;
        int[][] out = new int[cols][rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                out[c][rows - 1 - r] = rotate(brush[r][c]);
            }
        }
        return out;
    }
}
