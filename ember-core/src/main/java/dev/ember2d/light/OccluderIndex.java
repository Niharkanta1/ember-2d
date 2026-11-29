package dev.ember2d.light;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.LongMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.light.internal.Contour;

/**
 * Static occluder outlines in a grid (F-031): walls, tile outlines and shapes drawn in Tiled, added once and found
 * per light by area, so a light only looks at the outlines near it. Static {@link LightOccluder} components are added
 * here by {@link Lighting} automatically; adapters ({@link Occluders}) add map geometry.
 */
@PublicApi
public final class OccluderIndex {

    private final float cell;
    private final Array<Contour> contours = new Array<>(false, 64, Contour[]::new);
    private final IntArray free = new IntArray();
    private final LongMap<IntArray> grid = new LongMap<>();
    private int segments;
    private int stamp;

    /** @param cellSize grid cell size in world units */
    public OccluderIndex(float cellSize) {
        if (!(cellSize > 0f)) {
            throw new IllegalArgumentException("Occluder grid cell size must be > 0 (was " + cellSize + ")");
        }
        this.cell = cellSize;
    }

    /**
     * Adds an outline in world units: x0, y0, x1, y1, ... A closed polygon may be wound either way; an open line casts
     * from both sides. Returns a handle for {@link #removeStatic}.
     *
     * @throws IllegalArgumentException with fewer than 3 points (closed) or 2 points (open)
     */
    public int addStatic(float[] points, boolean closed, int layers, OccluderMode mode) {
        int n = points.length / 2;
        if (n < (closed ? 3 : 2)) {
            throw new IllegalArgumentException("An occluder outline needs at least " + (closed ? 3 : 2) + " points");
        }
        Contour c = new Contour();
        for (int i = 0; i < n; i++) {
            c.add(points[i * 2], points[i * 2 + 1]);
        }
        c.closed = closed;
        c.makeCounterClockwise();
        return add(c, layers, mode);
    }

    /** Adds a rectangle in world units. */
    public int addBox(float x, float y, float width, float height, int layers, OccluderMode mode) {
        return addStatic(new float[] {x, y, x + width, y, x + width, y + height, x, y + height}, true, layers, mode);
    }

    /** Adds an outline already wound with the solid side on the left (adapters). */
    int add(Contour c, int layers, OccluderMode mode) {
        c.layers = layers;
        c.mode = mode;
        c.alive = true;
        c.bounds();
        int handle;
        if (free.size > 0) {
            handle = free.pop();
            contours.set(handle, c);
        } else {
            handle = contours.size;
            contours.add(c);
        }
        forCells(c, handle, true);
        segments += c.edges();
        return handle;
    }

    /** Removes an outline; no effect for an unknown or removed handle. */
    public void removeStatic(int handle) {
        if (handle < 0 || handle >= contours.size) {
            return;
        }
        Contour c = contours.get(handle);
        if (c == null || !c.alive) {
            return;
        }
        forCells(c, handle, false);
        c.alive = false;
        segments -= c.edges();
        contours.set(handle, null);
        free.add(handle);
    }

    /** Edges of all static outlines. */
    public int staticSegmentCount() {
        return segments;
    }

    /** Removes everything. */
    public void clear() {
        contours.clear();
        free.clear();
        grid.clear();
        segments = 0;
    }

    /** Adds the live outlines overlapping the rectangle whose layers share a bit with {@code layerMask}. */
    void query(float x0, float y0, float x1, float y1, int layerMask, Array<Contour> out) {
        stamp++;
        int c0 = cell(x0);
        int c1 = cell(x1);
        int r0 = cell(y0);
        int r1 = cell(y1);
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                IntArray list = grid.get(key(c, r));
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.size; i++) {
                    Contour contour = contours.get(list.get(i));
                    if (contour == null || contour.stamp == stamp || (contour.layers & layerMask) == 0) {
                        continue;
                    }
                    contour.stamp = stamp;
                    if (contour.overlaps(x0, y0, x1, y1)) {
                        out.add(contour);
                    }
                }
            }
        }
    }

    private void forCells(Contour c, int handle, boolean add) {
        for (int r = cell(c.minY); r <= cell(c.maxY); r++) {
            for (int col = cell(c.minX); col <= cell(c.maxX); col++) {
                long k = key(col, r);
                IntArray list = grid.get(k);
                if (add) {
                    if (list == null) {
                        list = new IntArray(4);
                        grid.put(k, list);
                    }
                    list.add(handle);
                } else if (list != null) {
                    list.removeValue(handle);
                    if (list.size == 0) {
                        grid.remove(k);
                    }
                }
            }
        }
    }

    private int cell(float v) {
        return (int) Math.floor(v / cell);
    }

    private static long key(int x, int y) {
        return ((long) x << 32) ^ (y & 0xffffffffL);
    }
}
