package dev.ember2d.tilemap;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Objects;

/**
 * All per-tile shapes of a map (F-067), built once by {@link TileMap#shapes()}. Shapes are ordered by cell (row by
 * row from the bottom), then by layer and by their order in the tile.
 */
@PublicApi
public final class TileShapes {

    private final TileShape[] shapes;
    private final int width;
    private final int height;
    private final float cellWidth;
    private final float cellHeight;
    /** Index of the first shape of cell {@code y * width + x}; {@code cellStart[cells]} is the shape count. */
    private final int[] cellStart;
    /** How many cells a shape may reach outside its own cell (shapes larger than a cell, or drawn outside it). */
    private final int reachX;
    private final int reachY;
    private final int[] counts = new int[TileShapeUse.values().length];

    /** Takes shapes already sorted by cell. */
    TileShapes(List<TileShape> sorted, int width, int height, float cellWidth, float cellHeight) {
        this.shapes = sorted.toArray(new TileShape[0]);
        this.width = width;
        this.height = height;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.cellStart = new int[width * height + 1];
        float overX = 0f;
        float overY = 0f;
        for (TileShape s : shapes) {
            cellStart[s.cellY() * width + s.cellX() + 1]++;
            float cx = s.cellX() * cellWidth;
            float cy = s.cellY() * cellHeight;
            overX = Math.max(overX, Math.max(cx - s.minX(), s.maxX() - (cx + cellWidth)));
            overY = Math.max(overY, Math.max(cy - s.minY(), s.maxY() - (cy + cellHeight)));
            for (TileShapeUse use : TileShapeUse.values()) {
                if (s.has(use)) {
                    counts[use.ordinal()]++;
                }
            }
        }
        for (int i = 1; i < cellStart.length; i++) {
            cellStart[i] += cellStart[i - 1];
        }
        this.reachX = (int) Math.ceil(overX / cellWidth - 1e-4f);
        this.reachY = (int) Math.ceil(overY / cellHeight - 1e-4f);
    }

    /** The number of shapes. */
    public int size() {
        return shapes.length;
    }

    /** The number of shapes with this use. */
    public int count(TileShapeUse use) {
        return counts[Objects.requireNonNull(use, "use").ordinal()];
    }

    public TileShape get(int index) {
        return shapes[index];
    }

    /** Adds to {@code out} the shapes with this use placed from cell (x, y), on any layer. */
    public void inCell(int x, int y, TileShapeUse use, Array<TileShape> out) {
        Objects.requireNonNull(use, "use");
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return;
        }
        int cell = y * width + x;
        for (int i = cellStart[cell]; i < cellStart[cell + 1]; i++) {
            if (shapes[i].has(use)) {
                out.add(shapes[i]);
            }
        }
    }

    /** Whether a world point lies inside a closed shape with this use. */
    public boolean contains(float x, float y, TileShapeUse use) {
        Objects.requireNonNull(use, "use");
        int cx = (int) Math.floor(x / cellWidth);
        int cy = (int) Math.floor(y / cellHeight);
        int x0 = Math.max(0, cx - reachX);
        int x1 = Math.min(width - 1, cx + reachX);
        int y0 = Math.max(0, cy - reachY);
        int y1 = Math.min(height - 1, cy + reachY);
        for (int row = y0; row <= y1; row++) {
            for (int col = x0; col <= x1; col++) {
                int cell = row * width + col;
                for (int i = cellStart[cell]; i < cellStart[cell + 1]; i++) {
                    TileShape s = shapes[i];
                    if (s.has(use) && s.contains(x, y)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
