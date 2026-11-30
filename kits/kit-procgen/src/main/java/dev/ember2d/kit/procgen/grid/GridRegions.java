package dev.ember2d.kit.procgen.grid;

import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import java.util.Arrays;

/**
 * Connected regions of a grid (F-040): cells of the chosen kinds joined edge to edge (4-connected), labelled with an
 * iterative flood fill (no recursion). Reuse one instance for a grid size; {@link #label} reuses its arrays.
 */
@PublicApi
public final class GridRegions {

    private int[] labels = new int[0];
    private int[] stack = new int[0];
    private final IntArray sizes = new IntArray();
    private int width;
    private int height;

    /**
     * Labels the regions of cells whose kind is in {@code kinds} (a mask: bit k for kind k). Returns how many.
     * Cells outside every region get label -1.
     */
    public int label(IntGrid grid, long kinds) {
        width = grid.width();
        height = grid.height();
        int n = width * height;
        if (labels.length < n) {
            labels = new int[n];
            stack = new int[n];
        }
        Arrays.fill(labels, 0, n, -1);
        sizes.clear();
        int[] cells = grid.cells();
        int count = 0;
        for (int start = 0; start < n; start++) {
            if (labels[start] != -1 || !in(kinds, cells[start])) {
                continue;
            }
            int size = 0;
            int top = 0;
            stack[top++] = start;
            labels[start] = count;
            while (top > 0) {
                int i = stack[--top];
                size++;
                int x = i % width;
                int y = i / width;
                if (x > 0) {
                    top = push(i - 1, count, kinds, cells, top);
                }
                if (x < width - 1) {
                    top = push(i + 1, count, kinds, cells, top);
                }
                if (y > 0) {
                    top = push(i - width, count, kinds, cells, top);
                }
                if (y < height - 1) {
                    top = push(i + width, count, kinds, cells, top);
                }
            }
            sizes.add(size);
            count++;
        }
        return count;
    }

    private int push(int i, int label, long kinds, int[] cells, int top) {
        if (labels[i] == -1 && in(kinds, cells[i])) {
            labels[i] = label;
            stack[top++] = i;
        }
        return top;
    }

    private static boolean in(long mask, int kind) {
        return kind >= 0 && kind < 64 && (mask & (1L << kind)) != 0;
    }

    /** A mask of kinds for {@link #label}. */
    public static long mask(int... kinds) {
        long m = 0;
        for (int k : kinds) {
            m |= 1L << k;
        }
        return m;
    }

    /** The region of a cell after {@link #label}, or -1. */
    public int at(int x, int y) {
        return x < 0 || y < 0 || x >= width || y >= height ? -1 : labels[y * width + x];
    }

    public int size(int region) {
        return sizes.get(region);
    }

    public int count() {
        return sizes.size;
    }

    /** The biggest region, or -1 when there is none. */
    public int largest() {
        int best = -1;
        for (int i = 0; i < sizes.size; i++) {
            if (best < 0 || sizes.get(i) > sizes.get(best)) {
                best = i;
            }
        }
        return best;
    }
}
