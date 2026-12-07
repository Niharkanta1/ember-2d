package dev.ember2d.tilemap;

import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.PublicApi;

/**
 * One per-tile shape placed in the world (F-067): a shape drawn on a tile in Tiled's Tile Collision Editor, copied to
 * a cell that uses the tile, mirrored and turned with the cell's flips, in world units with y up.
 */
@PublicApi
public final class TileShape {

    /** The shape's kind after placement; a rotated rectangle or ellipse becomes a polygon. */
    public enum Kind { RECTANGLE, POLYGON, POLYLINE, ELLIPSE }

    private final Kind kind;
    private final int uses;
    private final float[] vertices;
    private final float minX;
    private final float minY;
    private final float maxX;
    private final float maxY;
    private final boolean oneWay;
    private final int occluderLayers;
    private final String occluderMode;
    private final int cellX;
    private final int cellY;
    private final String layer;
    private final MapProperties properties;

    TileShape(Kind kind, int uses, float[] vertices, boolean oneWay, int occluderLayers, String occluderMode,
            int cellX, int cellY, String layer, MapProperties properties) {
        this.kind = kind;
        this.uses = uses;
        this.vertices = vertices;
        float x0 = Float.POSITIVE_INFINITY;
        float y0 = Float.POSITIVE_INFINITY;
        float x1 = Float.NEGATIVE_INFINITY;
        float y1 = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < vertices.length; i += 2) {
            x0 = Math.min(x0, vertices[i]);
            x1 = Math.max(x1, vertices[i]);
            y0 = Math.min(y0, vertices[i + 1]);
            y1 = Math.max(y1, vertices[i + 1]);
        }
        this.minX = x0;
        this.minY = y0;
        this.maxX = x1;
        this.maxY = y1;
        this.oneWay = oneWay;
        this.occluderLayers = occluderLayers;
        this.occluderMode = occluderMode;
        this.cellX = cellX;
        this.cellY = cellY;
        this.layer = layer;
        this.properties = properties;
    }

    public Kind kind() {
        return kind;
    }

    public boolean has(TileShapeUse use) {
        return (uses & use.bit()) != 0;
    }

    /**
     * The outline as x, y pairs in world units. Closed shapes are wound counter-clockwise; an ellipse is returned as
     * 12 to 32 points. The array is shared: do not change it.
     */
    public float[] vertices() {
        return vertices;
    }

    /** The bounds in world units; for an ellipse, the bounding box of the ellipse. */
    public Rectangle bounds(Rectangle out) {
        return out.set(minX, minY, maxX - minX, maxY - minY);
    }

    /** False only for {@link Kind#POLYLINE}. */
    public boolean closed() {
        return kind != Kind.POLYLINE;
    }

    /** The {@code oneWay} property (collision shapes). */
    public boolean oneWay() {
        return oneWay;
    }

    /** The {@code occluderLayers} property, or -1 when the shape does not set it. */
    public int occluderLayers() {
        return occluderLayers;
    }

    /** The {@code occluderMode} property ({@code BEHIND} or {@code FULL}), or null when not set. */
    public String occluderMode() {
        return occluderMode;
    }

    /** The cell the shape was placed from. */
    public int cellX() {
        return cellX;
    }

    public int cellY() {
        return cellY;
    }

    /** The tile layer the shape was placed from. */
    public String layer() {
        return layer;
    }

    /** The Tiled object's own properties, shared by every copy of the tile: read them, do not change them. */
    public MapProperties properties() {
        return properties;
    }

    /** Whether a world point lies inside this shape; always false for a polyline. */
    public boolean contains(float x, float y) {
        if (kind == Kind.POLYLINE || x < minX || x > maxX || y < minY || y > maxY) {
            return false;
        }
        return Intersector.isPointInPolygon(vertices, 0, vertices.length, x, y);
    }

    float minX() {
        return minX;
    }

    float minY() {
        return minY;
    }

    float maxX() {
        return maxX;
    }

    float maxY() {
        return maxY;
    }

    @Override
    public String toString() {
        return "TileShape[" + kind + " at cell " + cellX + "," + cellY + " on " + layer + "]";
    }
}
