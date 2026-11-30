package dev.ember2d.kit.procgen.grid;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import java.util.Arrays;

/**
 * The level grid (F-040): a cell kind per cell (ids from {@link CellKinds}) in a flat int array, x right and y up
 * (row 0 is the bottom, like the engine's tile maps), plus named marks (start, exit, ...) and tagged regions (rooms).
 * Every generator writes it; the painter reads it.
 */
@PublicApi
public final class IntGrid {

    /** What {@link #get} returns outside the grid. */
    public static final int OUTSIDE = -1;

    private final int width;
    private final int height;
    private final int[] cells;
    private final ObjectMap<String, GridPoint2> marks = new ObjectMap<>();
    private final Array<Region> regions = new Array<>();

    public IntGrid(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("grid size must be > 0 (was " + width + "x" + height + ")");
        }
        this.width = width;
        this.height = height;
        cells = new int[width * height];
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean inside(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    /** The kind at a cell, or {@link #OUTSIDE}. */
    public int get(int x, int y) {
        return inside(x, y) ? cells[y * width + x] : OUTSIDE;
    }

    /** Sets a cell; outside the grid it does nothing. */
    public void set(int x, int y, int kind) {
        if (inside(x, y)) {
            cells[y * width + x] = kind;
        }
    }

    public void fill(int kind) {
        Arrays.fill(cells, kind);
    }

    /** Fills a rectangle (clipped to the grid). */
    public void fill(int x, int y, int w, int h, int kind) {
        for (int j = Math.max(0, y); j < Math.min(height, y + h); j++) {
            for (int i = Math.max(0, x); i < Math.min(width, x + w); i++) {
                cells[j * width + i] = kind;
            }
        }
    }

    public int count(int kind) {
        int n = 0;
        for (int c : cells) {
            if (c == kind) {
                n++;
            }
        }
        return n;
    }

    /** The cells as a flat array, row by row from the bottom (live: changes show in the grid). */
    public int[] cells() {
        return cells;
    }

    /** Copies another grid of the same size (cells, marks and regions). */
    public void copyFrom(IntGrid other) {
        if (other.width != width || other.height != height) {
            throw new IllegalArgumentException("grid sizes differ");
        }
        System.arraycopy(other.cells, 0, cells, 0, cells.length);
        marks.clear();
        for (ObjectMap.Entry<String, GridPoint2> e : other.marks.entries()) {
            marks.put(e.key, new GridPoint2(e.value));
        }
        regions.clear();
        for (Region r : other.regions) {
            regions.add(new Region(r.tag, r.x, r.y, r.width, r.height));
        }
    }

    /** Clears cells (to kind 0), marks and regions. */
    public void clear() {
        Arrays.fill(cells, 0);
        marks.clear();
        regions.clear();
    }

    public void mark(String name, int x, int y) {
        GridPoint2 p = marks.get(name);
        if (p == null) {
            marks.put(name, new GridPoint2(x, y));
        } else {
            p.set(x, y);
        }
    }

    /** A mark, or null. */
    public GridPoint2 mark(String name) {
        return marks.get(name);
    }

    public ObjectMap.Keys<String> markNames() {
        return marks.keys();
    }

    /** Adds a tagged region (a room, an area); returns it. */
    public Region region(String tag, int x, int y, int w, int h) {
        Region r = new Region(tag, x, y, w, h);
        regions.add(r);
        return r;
    }

    public Array<Region> regions() {
        return regions;
    }

    /** A rectangle of the grid with a tag. */
    public static final class Region {
        public final String tag;
        public final int x;
        public final int y;
        public final int width;
        public final int height;

        public Region(String tag, int x, int y, int width, int height) {
            this.tag = tag;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public boolean contains(int cx, int cy) {
            return cx >= x && cy >= y && cx < x + width && cy < y + height;
        }

        public int centerX() {
            return x + width / 2;
        }

        public int centerY() {
            return y + height / 2;
        }
    }
}
