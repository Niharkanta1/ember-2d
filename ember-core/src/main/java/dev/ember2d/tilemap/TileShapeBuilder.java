package dev.ember2d.tilemap;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.EllipseMapObject;
import com.badlogic.gdx.maps.objects.PolygonMapObject;
import com.badlogic.gdx.maps.objects.PolylineMapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.math.Ellipse;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Log;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Builds {@link TileShapes} from the object groups Tiled stores on tiles (F-067). */
final class TileShapeBuilder {

    static final String USE = "use";
    static final String OCCLUDER_LAYERS = "occluderLayers";
    static final String OCCLUDER_MODE = "occluderMode";

    private static final Log LOG = Log.get("tilemap");

    /** A shape as drawn on the tile: tile pixels, y up, origin at the tile image's bottom-left corner. */
    private record Template(TileShape.Kind kind, int uses, float[] points, boolean oneWay, int occluderLayers,
            String occluderMode, MapProperties properties) {
    }

    private final String source;
    private final float pixelScale;
    private final Map<TiledMapTile, List<Template>> templates = new IdentityHashMap<>();
    private final Map<String, Set<Integer>> problems = new LinkedHashMap<>();

    private TileShapeBuilder(String source, float pixelScale) {
        this.source = source;
        this.pixelScale = pixelScale;
    }

    static TileShapes build(String source, List<MapLayer> leaves, int width, int height, float tileWidth,
            float tileHeight, float pixelScale) {
        TileShapeBuilder b = new TileShapeBuilder(source, pixelScale);
        List<TileShape> placed = new ArrayList<>();
        for (MapLayer layer : leaves) {
            if (layer instanceof TiledMapTileLayer tiles) {
                b.place(tiles, width, height, tileWidth, tileHeight, placed);
            }
        }
        placed.sort(Comparator.comparingInt(s -> s.cellY() * width + s.cellX()));   // stable: layer order kept
        b.report();
        TileShapes shapes = new TileShapes(placed, width, height, tileWidth, tileHeight);
        LOG.debug("Tiled map " + source + ": " + shapes.size() + " tile shapes (" + shapes.count(TileShapeUse.COLLISION)
                + " collision, " + shapes.count(TileShapeUse.OCCLUDER) + " occluder, "
                + shapes.count(TileShapeUse.NAV) + " nav)");
        return shapes;
    }

    /**
     * A grid {@code subdivisions} times finer than the map: a sub-cell is solid when its parent cell is solid, or its
     * centre is inside a NAV shape, or (when asked) inside a COLLISION shape that is not one-way.
     */
    static TileGrid navGrid(TileGrid cells, TileShapes shapes, int subdivisions, boolean collisionShapesBlock) {
        if (subdivisions != 1 && subdivisions != 2 && subdivisions != 4 && subdivisions != 8) {
            throw new IllegalArgumentException("subdivisions must be 1, 2, 4 or 8 (was " + subdivisions + ")");
        }
        int s = subdivisions;
        TileGrid grid = new TileGrid(cells.width() * s, cells.height() * s, cells.cellWidth() / s,
                cells.cellHeight() / s);
        for (int y = 0; y < cells.height(); y++) {
            for (int x = 0; x < cells.width(); x++) {
                if (cells.solid(x, y)) {
                    for (int sy = 0; sy < s; sy++) {
                        for (int sx = 0; sx < s; sx++) {
                            grid.setSolid(x * s + sx, y * s + sy, true);
                        }
                    }
                }
            }
        }
        float cw = grid.cellWidth();
        float ch = grid.cellHeight();
        for (int i = 0; i < shapes.size(); i++) {
            TileShape shape = shapes.get(i);
            boolean blocks = shape.has(TileShapeUse.NAV)
                    || (collisionShapesBlock && shape.has(TileShapeUse.COLLISION) && !shape.oneWay());
            if (!blocks || !shape.closed()) {
                continue;
            }
            int x0 = Math.max(0, (int) Math.floor(shape.minX() / cw));
            int x1 = Math.min(grid.width() - 1, (int) Math.floor(shape.maxX() / cw));
            int y0 = Math.max(0, (int) Math.floor(shape.minY() / ch));
            int y1 = Math.min(grid.height() - 1, (int) Math.floor(shape.maxY() / ch));
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    if (shape.contains((x + 0.5f) * cw, (y + 0.5f) * ch)) {
                        grid.setSolid(x, y, true);
                    }
                }
            }
        }
        return grid;
    }

    private void place(TiledMapTileLayer tiles, int width, int height, float tileWidth, float tileHeight,
            List<TileShape> out) {
        int w = Math.min(width, tiles.getWidth());
        int h = Math.min(height, tiles.getHeight());
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                TiledMapTileLayer.Cell cell = tiles.getCell(x, y);
                if (cell == null || cell.getTile() == null) {
                    continue;
                }
                TiledMapTile tile = cell.getTile();
                List<Template> list = templates.computeIfAbsent(tile, this::read);
                if (list.isEmpty()) {
                    continue;
                }
                TextureRegion region = tile.getTextureRegion();
                float rw = region != null && region.getRegionWidth() > 0 ? region.getRegionWidth()
                        : tileWidth / pixelScale;
                float rh = region != null && region.getRegionHeight() > 0 ? region.getRegionHeight()
                        : tileHeight / pixelScale;
                float ox = x * tileWidth + tile.getOffsetX() * pixelScale;
                float oy = y * tileHeight + tile.getOffsetY() * pixelScale;
                for (Template t : list) {
                    float[] v = transform(t.points, rw, rh, cell.getFlipHorizontally(), cell.getFlipVertically(),
                            cell.getRotation(), ox, oy, pixelScale);
                    if (t.kind != TileShape.Kind.POLYLINE) {
                        counterClockwise(v);
                    }
                    out.add(new TileShape(t.kind, t.uses, v, t.oneWay, t.occluderLayers, t.occluderMode, x, y,
                            tiles.getName(), t.properties));
                }
            }
        }
    }

    /**
     * Places tile points in the world the way the map renderer draws the cell: mirror first, then turn
     * counter-clockwise in quarter turns (libGDX keeps Tiled's diagonal flip as a rotation plus a mirror).
     */
    static float[] transform(float[] points, float rw, float rh, boolean flipX, boolean flipY, int rotation,
            float originX, float originY, float scale) {
        float[] out = new float[points.length];
        int turns = ((rotation % 4) + 4) % 4;
        for (int i = 0; i < points.length; i += 2) {
            float u = points[i] / rw;
            float v = points[i + 1] / rh;
            if (flipX) {
                u = 1f - u;
            }
            if (flipY) {
                v = 1f - v;
            }
            for (int k = 0; k < turns; k++) {
                float t = u;
                u = 1f - v;
                v = t;
            }
            out[i] = originX + u * rw * scale;
            out[i + 1] = originY + v * rh * scale;
        }
        return out;
    }

    private void counterClockwise(float[] v) {
        float area = 0f;
        int n = v.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += v[i * 2] * v[j * 2 + 1] - v[j * 2] * v[i * 2 + 1];
        }
        if (area < 0f) {
            for (int i = 0, j = n - 1; i < j; i++, j--) {
                float tx = v[i * 2];
                float ty = v[i * 2 + 1];
                v[i * 2] = v[j * 2];
                v[i * 2 + 1] = v[j * 2 + 1];
                v[j * 2] = tx;
                v[j * 2 + 1] = ty;
            }
        }
    }

    private List<Template> read(TiledMapTile tile) {
        List<Template> list = new ArrayList<>();
        if (tile.getObjects() == null) {
            return list;
        }
        for (MapObject object : tile.getObjects()) {
            MapProperties p = object.getProperties();
            int uses = uses(p, tile.getId());
            if (uses == 0) {
                continue;
            }
            TileShape.Kind kind;
            float[] points;
            float pivotX;
            float pivotY;
            if (object instanceof RectangleMapObject r) {
                Rectangle b = r.getRectangle();
                if (!(b.width > 0f) || !(b.height > 0f)) {
                    problem("rectangles without width or height are skipped", tile.getId());
                    continue;
                }
                kind = TileShape.Kind.RECTANGLE;
                points = new float[] {b.x, b.y, b.x + b.width, b.y, b.x + b.width, b.y + b.height, b.x,
                        b.y + b.height};
                pivotX = b.x;
                pivotY = b.y + b.height;
            } else if (object instanceof PolygonMapObject poly) {
                points = poly.getPolygon().getTransformedVertices().clone();
                if (points.length < 6) {
                    problem("polygons with fewer than 3 points are skipped", tile.getId());
                    continue;
                }
                kind = TileShape.Kind.POLYGON;
                pivotX = poly.getPolygon().getX();
                pivotY = poly.getPolygon().getY();
            } else if (object instanceof PolylineMapObject line) {
                points = line.getPolyline().getTransformedVertices().clone();
                if (points.length < 4) {
                    problem("polylines with fewer than 2 points are skipped", tile.getId());
                    continue;
                }
                kind = TileShape.Kind.POLYLINE;
                pivotX = line.getPolyline().getX();
                pivotY = line.getPolyline().getY();
            } else if (object instanceof EllipseMapObject e) {
                Ellipse el = e.getEllipse();
                if (!(el.width > 0f) || !(el.height > 0f)) {
                    problem("ellipses without width or height are skipped", tile.getId());
                    continue;
                }
                kind = TileShape.Kind.ELLIPSE;
                points = ellipse(el.x + el.width / 2f, el.y + el.height / 2f, el.width / 2f, el.height / 2f);
                pivotX = el.x;
                pivotY = el.y + el.height;
            } else {
                problem("points, text and tile objects are ignored", tile.getId());
                continue;
            }
            float rotation = number(p.get("rotation"), 0f);
            if (rotation != 0f) {
                rotate(points, pivotX, pivotY, -rotation);   // Tiled turns clockwise on screen
                if (kind != TileShape.Kind.POLYLINE) {
                    kind = TileShape.Kind.POLYGON;
                }
            }
            boolean oneWay = Boolean.TRUE.equals(p.get(TileMap.ONE_WAY));
            Object layers = p.get(OCCLUDER_LAYERS);
            int occluderLayers = layers instanceof Number n ? n.intValue() : -1;
            Object mode = p.get(OCCLUDER_MODE);
            list.add(new Template(kind, uses, points, oneWay, occluderLayers,
                    mode == null ? null : mode.toString().trim().toUpperCase(Locale.ROOT), p));
        }
        return list;
    }

    private int uses(MapProperties p, int tileId) {
        Object use = p.get(USE);
        if (use != null) {
            int bits = 0;
            for (String token : use.toString().split(",")) {
                String t = token.trim();
                if (t.isEmpty()) {
                    continue;
                }
                TileShapeUse u = parse(t);
                if (u == null) {
                    problem("unknown use \"" + t + "\" ignored (expected collision, occluder or nav)", tileId);
                } else {
                    bits |= u.bit();
                }
            }
            return bits;
        }
        Object type = p.get("type");
        if (type == null || type.toString().isBlank()) {
            return TileShapeUse.COLLISION.bit();
        }
        TileShapeUse u = parse(type.toString().trim());
        if (u == null) {
            problem("shapes of class \"" + type + "\" are ignored (expected collision, occluder or nav)", tileId);
            return 0;
        }
        return u.bit();
    }

    private static TileShapeUse parse(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "collision" -> TileShapeUse.COLLISION;
            case "occluder" -> TileShapeUse.OCCLUDER;
            case "nav" -> TileShapeUse.NAV;
            default -> null;
        };
    }

    private float[] ellipse(float cx, float cy, float rx, float ry) {
        // A multiple of 4, so the points at 0, 90, 180 and 270 degrees keep the bounds exact.
        int n = MathUtils.clamp(Math.round(12 + Math.max(rx, ry) * pixelScale * 8), 12, 32) / 4 * 4;
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            float a = MathUtils.PI2 * i / n;
            out[i * 2] = cx + MathUtils.cos(a) * rx;
            out[i * 2 + 1] = cy + MathUtils.sin(a) * ry;
        }
        return out;
    }

    private static void rotate(float[] points, float px, float py, float degrees) {
        float cos = MathUtils.cosDeg(degrees);
        float sin = MathUtils.sinDeg(degrees);
        for (int i = 0; i < points.length; i += 2) {
            float dx = points[i] - px;
            float dy = points[i + 1] - py;
            points[i] = px + dx * cos - dy * sin;
            points[i + 1] = py + dx * sin + dy * cos;
        }
    }

    private static float number(Object value, float fallback) {
        return value instanceof Number n ? n.floatValue() : fallback;
    }

    private void problem(String reason, int tileId) {
        problems.computeIfAbsent(reason, k -> new TreeSet<>()).add(tileId);
    }

    private void report() {
        for (Map.Entry<String, Set<Integer>> e : problems.entrySet()) {
            LOG.warn("Tiled map " + source + ": tile shapes: " + e.getKey() + " (tile gids " + e.getValue() + ")");
        }
    }
}
