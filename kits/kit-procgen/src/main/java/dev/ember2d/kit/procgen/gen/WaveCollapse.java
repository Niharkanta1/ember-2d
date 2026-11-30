package dev.ember2d.kit.procgen.gen;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.RandomXS;
import java.util.Arrays;

/**
 * Wave function collapse, simple tiled model (F-040): learns which tiles may sit next to which (right and up, and
 * so left and down) and how often each appears from a sample, then fills an output grid so every neighbouring pair
 * was seen in the sample. Each cell keeps the tiles still possible as a bitset; the cell with the fewest choices is
 * decided (by the tiles' frequencies) and the consequences propagated; a contradiction goes back to the last
 * decision (at most {@code backtracks} times) and bans that choice.
 *
 * <p>Up to 1,024 distinct tiles. Not periodic: the output's edges are free.
 */
@PublicApi
public final class WaveCollapse {

    private static final int RIGHT = 0;
    private static final int UP = 1;
    private static final int LEFT = 2;
    private static final int DOWN = 3;

    private final int[] tiles;          // index -> sample value
    private final float[] weights;
    private final long[][][] allowed;   // [direction][tile] -> bitset of neighbours
    private final int words;

    /**
     * Learns from a sample.
     *
     * @param sample values per cell (row by row from the bottom); 0 is a cell to ignore
     */
    public WaveCollapse(int[] sample, int width, int height) {
        int[] distinct = Arrays.stream(sample).filter(v -> v != 0).distinct().sorted().toArray();
        if (distinct.length == 0) {
            throw new IllegalArgumentException("the sample has no tiles");
        }
        if (distinct.length > 1024) {
            throw new IllegalArgumentException("the sample has " + distinct.length + " distinct tiles; at most 1024");
        }
        tiles = distinct;
        weights = new float[tiles.length];
        words = (tiles.length + 63) / 64;
        allowed = new long[4][tiles.length][words];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int a = index(sample[y * width + x]);
                if (a < 0) {
                    continue;
                }
                weights[a]++;
                if (x + 1 < width) {
                    int b = index(sample[y * width + x + 1]);
                    if (b >= 0) {
                        set(allowed[RIGHT][a], b);
                        set(allowed[LEFT][b], a);
                    }
                }
                if (y + 1 < height) {
                    int b = index(sample[(y + 1) * width + x]);
                    if (b >= 0) {
                        set(allowed[UP][a], b);
                        set(allowed[DOWN][b], a);
                    }
                }
            }
        }
    }

    private int index(int value) {
        return value == 0 ? -1 : Arrays.binarySearch(tiles, value);
    }

    /** How many distinct tiles the sample has. */
    public int tileCount() {
        return tiles.length;
    }

    /**
     * Fills {@code out} (width x height values of the sample) or returns false when every allowed backtrack ended in a
     * contradiction.
     */
    public boolean generate(int width, int height, RandomXS rng, int backtracks, int[] out) {
        int n = width * height;
        long[] wave = new long[n * words];
        long[] full = new long[words];
        for (int t = 0; t < tiles.length; t++) {
            set(full, t);
        }
        for (int i = 0; i < n; i++) {
            System.arraycopy(full, 0, wave, i * words, words);
        }
        long[][] saved = new long[Math.max(1, Math.min(backtracks, 64))][];
        int[] savedCell = new int[saved.length];
        int[] savedTile = new int[saved.length];
        int depth = 0;
        int left = backtracks;
        int[] stack = new int[n];
        long[] scratch = new long[words];
        while (true) {
            int cell = lowest(wave, n, rng);
            if (cell == -2) {
                // a contradiction: undo the last decision and ban it
                if (depth == 0 || left-- <= 0) {
                    return false;
                }
                depth--;
                wave = saved[depth];
                clear(wave, savedCell[depth] * words, savedTile[depth]);
                if (!propagate(wave, width, height, savedCell[depth], stack, scratch)) {
                    // the ban leaves no way either: empty the cell so the next pass goes back further
                    Arrays.fill(wave, savedCell[depth] * words, savedCell[depth] * words + words, 0L);
                }
                continue;
            }
            if (cell == -1) {
                break;   // all decided
            }
            int tile = choose(wave, cell, rng);
            if (depth < saved.length) {
                saved[depth] = wave.clone();
                savedCell[depth] = cell;
                savedTile[depth] = tile;
                depth++;
            } else {
                System.arraycopy(saved, 1, saved, 0, saved.length - 1);   // forget the oldest decision
                System.arraycopy(savedCell, 1, savedCell, 0, saved.length - 1);
                System.arraycopy(savedTile, 1, savedTile, 0, saved.length - 1);
                saved[saved.length - 1] = wave.clone();
                savedCell[saved.length - 1] = cell;
                savedTile[saved.length - 1] = tile;
            }
            Arrays.fill(wave, cell * words, cell * words + words, 0L);
            set(wave, cell * words, tile);
            if (!propagate(wave, width, height, cell, stack, scratch)) {
                Arrays.fill(wave, cell * words, cell * words + words, 0L);   // marks the contradiction
            }
        }
        for (int i = 0; i < n; i++) {
            out[i] = tiles[first(wave, i * words)];
        }
        return true;
    }

    /** The undecided cell with the fewest choices (ties by a little noise), -1 when all are decided, -2 on a cell
     * with none. */
    private int lowest(long[] wave, int n, RandomXS rng) {
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int count = 0;
            for (int k = 0; k < words; k++) {
                count += Long.bitCount(wave[i * words + k]);
            }
            if (count == 0) {
                return -2;
            }
            if (count == 1) {
                continue;
            }
            float score = count + rng.nextFloat() * 0.5f;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private int choose(long[] wave, int cell, RandomXS rng) {
        float total = 0f;
        for (int t = 0; t < tiles.length; t++) {
            if (has(wave, cell * words, t)) {
                total += weights[t];
            }
        }
        float v = rng.nextFloat() * total;
        int last = -1;
        for (int t = 0; t < tiles.length; t++) {
            if (has(wave, cell * words, t)) {
                last = t;
                v -= weights[t];
                if (v < 0f) {
                    return t;
                }
            }
        }
        return last;
    }

    /** Removes the tiles no longer supported, spreading from a changed cell; false on a contradiction. */
    private boolean propagate(long[] wave, int width, int height, int start, int[] stack, long[] scratch) {
        int top = 0;
        stack[top++] = start;
        boolean[] queued = new boolean[width * height];
        queued[start] = true;
        while (top > 0) {
            int cell = stack[--top];
            queued[cell] = false;
            int x = cell % width;
            int y = cell / width;
            for (int dir = 0; dir < 4; dir++) {
                int nx = x + (dir == RIGHT ? 1 : dir == LEFT ? -1 : 0);
                int ny = y + (dir == UP ? 1 : dir == DOWN ? -1 : 0);
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                Arrays.fill(scratch, 0L);
                for (int t = 0; t < tiles.length; t++) {
                    if (has(wave, cell * words, t)) {
                        long[] a = allowed[dir][t];
                        for (int k = 0; k < words; k++) {
                            scratch[k] |= a[k];
                        }
                    }
                }
                int n = ny * width + nx;
                boolean changed = false;
                boolean any = false;
                for (int k = 0; k < words; k++) {
                    long before = wave[n * words + k];
                    long after = before & scratch[k];
                    if (after != before) {
                        wave[n * words + k] = after;
                        changed = true;
                    }
                    any |= after != 0L;
                }
                if (!any) {
                    return false;
                }
                if (changed && !queued[n]) {
                    if (top >= stack.length) {
                        return false;
                    }
                    queued[n] = true;
                    stack[top++] = n;
                }
            }
        }
        return true;
    }

    private int first(long[] wave, int offset) {
        for (int k = 0; k < words; k++) {
            if (wave[offset + k] != 0L) {
                return k * 64 + Long.numberOfTrailingZeros(wave[offset + k]);
            }
        }
        return 0;
    }

    private static void set(long[] bits, int t) {
        bits[t >> 6] |= 1L << (t & 63);
    }

    private static void set(long[] bits, int offset, int t) {
        bits[offset + (t >> 6)] |= 1L << (t & 63);
    }

    private static void clear(long[] bits, int offset, int t) {
        bits[offset + (t >> 6)] &= ~(1L << (t & 63));
    }

    private static boolean has(long[] bits, int offset, int t) {
        return (bits[offset + (t >> 6)] & (1L << (t & 63))) != 0L;
    }
}
