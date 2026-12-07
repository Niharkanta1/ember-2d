package dev.ember2d.light;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.EllipseMapObject;
import com.badlogic.gdx.maps.objects.PolygonMapObject;
import com.badlogic.gdx.maps.objects.PolylineMapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.math.Ellipse;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.light.internal.Contour;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileShape;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/** Adapters that fill an {@link OccluderIndex} from level geometry (F-031). */
@PublicApi
public final class Occluders {

    private static final Log LOG = Log.get("light");

    private static final int RIGHT = 0;
    private static final int UP = 1;
    private static final int LEFT = 2;
    private static final int DOWN = 3;

    private Occluders() {
    }

    /**
     * Adds the outlines of the grid's solid cells: each connected solid area becomes one outline (holes included),
     * with straight runs merged, so a wall of 50 tiles is a handful of edges. Returns the number of outlines.
     */
    public static int fromTileGrid(OccluderIndex index, TileGrid grid, int layers) {
        return fromTileGrid(index, grid, layers, OccluderMode.BEHIND);
    }

    public static int fromTileGrid(OccluderIndex index, TileGrid grid, int layers, OccluderMode mode) {
        int w = grid.width();
        int h = grid.height();
        int stride = w + 1;
        int vertices = (w + 1) * (h + 1);
        // up to two outgoing boundary edges per grid point (two at diagonal touches)
        int[] outA = new int[vertices];
        int[] outB = new int[vertices];
        int[] dirA = new int[vertices];
        int[] dirB = new int[vertices];
        java.util.Arrays.fill(outA, -1);
        java.util.Arrays.fill(outB, -1);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!grid.solid(x, y)) {
                    continue;
                }
                // directed edges with the solid cell on their left
                if (!solid(grid, x, y - 1)) {
                    edge(outA, outB, dirA, dirB, y * stride + x, y * stride + x + 1, RIGHT);
                }
                if (!solid(grid, x + 1, y)) {
                    edge(outA, outB, dirA, dirB, y * stride + x + 1, (y + 1) * stride + x + 1, UP);
                }
                if (!solid(grid, x, y + 1)) {
                    edge(outA, outB, dirA, dirB, (y + 1) * stride + x + 1, (y + 1) * stride + x, LEFT);
                }
                if (!solid(grid, x - 1, y)) {
                    edge(outA, outB, dirA, dirB, (y + 1) * stride + x, y * stride + x, DOWN);
                }
            }
        }
        float cw = grid.cellWidth();
        float ch = grid.cellHeight();
        int outlines = 0;
        for (int start = 0; start < vertices; start++) {
            while (outA[start] >= 0 || outB[start] >= 0) {
                Contour c = new Contour();
                c.closed = true;
                int v = start;
                int lastDir = -1;
                do {
                    int next;
                    int dir;
                    if (outA[v] >= 0) {
                        next = outA[v];
                        dir = dirA[v];
                        outA[v] = -1;
                    } else {
                        next = outB[v];
                        dir = dirB[v];
                        outB[v] = -1;
                    }
                    if (dir != lastDir) {
                        c.add((v % stride) * cw, (v / stride) * ch);   // a corner: keep it
                        lastDir = dir;
                    }
                    v = next;
                } while (v != start && (outA[v] >= 0 || outB[v] >= 0));
                if (c.count >= 3) {
                    index.add(c, layers, mode);
                    outlines++;
                }
            }
        }
        return outlines;
    }

    private static boolean solid(TileGrid grid, int x, int y) {
        return x >= 0 && y >= 0 && x < grid.width() && y < grid.height() && grid.solid(x, y);
    }

    private static void edge(int[] outA, int[] outB, int[] dirA, int[] dirB, int from, int to, int dir) {
        if (outA[from] < 0) {
            outA[from] = to;
            dirA[from] = dir;
        } else {
            outB[from] = to;
            dirB[from] = dir;
        }
    }

    /**
     * Adds the rectangles, polygons, polylines and ellipses of a Tiled object layer. An object's properties may set
     * {@code occluderMode} ({@code BEHIND} or {@code FULL}) and {@code occluderLayers} (an int mask). Returns the
     * number of outlines.
     *
     * @throws IllegalArgumentException if the map has no layer of that name
     */
    public static int fromMapObjects(OccluderIndex index, TileMap map, String layerName, int layers) {
        MapLayer layer = map.tiled().getLayers().get(layerName);
        if (layer == null) {
            throw new IllegalArgumentException(map.source() + ": no object layer \"" + layerName + "\"");
        }
        float scale = map.tileWidth() / map.tiled().getProperties().get("tilewidth", 16, Integer.class);
        int count = 0;
        for (MapObject object : layer.getObjects()) {
            MapProperties p = object.getProperties();
            int l = p.get("occluderLayers", layers, Integer.class);
            OccluderMode mode = OccluderMode.valueOf(p.get("occluderMode", "BEHIND", String.class));
            if (object instanceof RectangleMapObject r) {
                Rectangle b = r.getRectangle();
                index.addBox(b.x * scale, b.y * scale, b.width * scale, b.height * scale, l, mode);
            } else if (object instanceof PolygonMapObject poly) {
                index.addStatic(scaled(poly.getPolygon().getTransformedVertices(), scale), true, l, mode);
            } else if (object instanceof PolylineMapObject line) {
                index.addStatic(scaled(line.getPolyline().getTransformedVertices(), scale), false, l, mode);
            } else if (object instanceof EllipseMapObject e) {
                Ellipse el = e.getEllipse();
                index.addStatic(ellipse((el.x + el.width / 2f) * scale, (el.y + el.height / 2f) * scale,
                        el.width / 2f * scale, el.height / 2f * scale), true, l, mode);
            } else {
                continue;
            }
            count++;
        }
        return count;
    }

    /**
     * Adds every OCCLUDER shape drawn on the map's tiles (F-067), with mode {@link OccluderMode#BEHIND}. Returns the
     * number of outlines.
     */
    public static int fromTileShapes(OccluderIndex index, TileShapes shapes, int layers) {
        return fromTileShapes(index, shapes, layers, OccluderMode.BEHIND);
    }

    /**
     * Adds every OCCLUDER shape drawn on the map's tiles (F-067). A shape's own {@code occluderLayers} and
     * {@code occluderMode} properties win over the arguments; an unknown mode is logged and the argument is used.
     * Returns the number of outlines.
     */
    public static int fromTileShapes(OccluderIndex index, TileShapes shapes, int layers, OccluderMode mode) {
        Objects.requireNonNull(index, "index");
        Objects.requireNonNull(shapes, "shapes");
        Objects.requireNonNull(mode, "mode");
        int count = 0;
        Set<String> badModes = null;
        for (int i = 0; i < shapes.size(); i++) {
            TileShape s = shapes.get(i);
            if (!s.has(TileShapeUse.OCCLUDER)) {
                continue;
            }
            int l = s.occluderLayers() >= 0 ? s.occluderLayers() : layers;
            OccluderMode m = mode;
            if (s.occluderMode() != null) {
                try {
                    m = OccluderMode.valueOf(s.occluderMode());
                } catch (IllegalArgumentException e) {
                    if (badModes == null) {
                        badModes = new TreeSet<>();
                    }
                    badModes.add(s.occluderMode());
                }
            }
            index.addStatic(s.vertices(), s.closed(), l, m);
            count++;
        }
        if (badModes != null) {
            LOG.warn("Tile shapes: unknown occluderMode " + badModes + " (expected BEHIND or FULL); used " + mode);
        }
        return count;
    }

    private static float[] scaled(float[] v, float scale) {
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] * scale;
        }
        return out;
    }

    /** Sides used for a circle or ellipse of this radius in world units: 12 to 32. */
    static int sides(float radius) {
        return MathUtils.clamp(Math.round(12 + radius * 8), 12, 32);
    }

    static float[] ellipse(float cx, float cy, float rx, float ry) {
        int n = sides(Math.max(rx, ry));
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float a = MathUtils.PI2 * i / n;
            out[i * 2] = cx + MathUtils.cos(a) * rx;
            out[i * 2 + 1] = cy + MathUtils.sin(a) * ry;
        }
        return out;
    }
}
