package dev.ember2d.editor.map;

import dev.ember2d.editor.map.TileShapeDocument.Kind;
import dev.ember2d.editor.map.TileShapeDocument.Shape;
import dev.ember2d.editor.map.TileShapeDocument.Use;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * View › Tile Shapes (F-067): the shapes of every placed tile, turned and mirrored with the cell's flip bits, for
 * the canvas to draw coloured by use (collision red, occluder yellow, nav blue). Pure geometry; the panel draws it.
 */
final class TileShapeOverlay {

    /**
     * One shape at one cell. {@code points} are x, y pairs in tile pixels, y up, from the bottom-left of the tile
     * image placed at the cell (the same frame the runtime places shapes in before scaling to world units).
     */
    record Placed(String layer, int cellX, int cellY, float[] points, boolean closed, Set<Use> uses,
                  float imageWidth, float imageHeight) {
    }

    private static final int ELLIPSE_POINTS = 24;

    private TileShapeOverlay() {
    }

    /** Every shape of every visible tile layer, in layer order. */
    static List<Placed> placed(MapDocument doc, Predicate<String> hidden) {
        Map<MapDocument.Tileset, Map<Integer, List<Shape>>> byTileset = new HashMap<>();
        for (MapDocument.Tileset ts : doc.tilesets()) {
            byTileset.put(ts, TileShapeDocument.all(doc, ts));
        }
        List<Placed> out = new ArrayList<>();
        if (byTileset.values().stream().allMatch(Map::isEmpty)) {
            return out;
        }
        for (MapDocument.TileLayerRef layer : doc.tileLayers()) {
            if (hidden.test(layer.path())) {
                continue;
            }
            for (int y = 0; y < layer.height(); y++) {
                for (int x = 0; x < layer.width(); x++) {
                    int gid = doc.gid(layer, x, y);
                    if ((gid & TilePaint.GID_MASK) == 0) {
                        continue;
                    }
                    MapDocument.Tileset ts = doc.tilesetOf(gid);
                    if (ts == null) {
                        continue;
                    }
                    List<Shape> shapes = byTileset.get(ts).get((gid & TilePaint.GID_MASK) - ts.firstGid());
                    if (shapes == null) {
                        continue;
                    }
                    boolean h = (gid & TilePaint.FLIP_H) != 0;
                    boolean v = (gid & TilePaint.FLIP_V) != 0;
                    boolean d = (gid & TilePaint.FLIP_D) != 0;
                    for (Shape s : shapes) {
                        if (s.kind() == Kind.OTHER || s.uses().isEmpty() || TileShapeDocument.problem(s) != null) {
                            continue;
                        }
                        out.add(new Placed(layer.path(), x, y,
                                place(s, ts.tileWidth(), ts.tileHeight(), h, v, d),
                                s.kind() != Kind.POLYLINE, s.uses(), ts.tileWidth(), ts.tileHeight()));
                    }
                }
            }
        }
        return out;
    }

    /** The shape's outline in tile pixels with y down, rotation applied (an ellipse as 24 points). */
    static float[] outline(Shape s) {
        float[] pts;
        switch (s.kind()) {
            case RECTANGLE -> pts = new float[] {s.x(), s.y(), s.x() + s.width(), s.y(), s.x() + s.width(),
                s.y() + s.height(), s.x(), s.y() + s.height()};
            case ELLIPSE -> {
                pts = new float[ELLIPSE_POINTS * 2];
                float cx = s.x() + s.width() / 2f;
                float cy = s.y() + s.height() / 2f;
                for (int i = 0; i < ELLIPSE_POINTS; i++) {
                    double a = Math.PI * 2 * i / ELLIPSE_POINTS;
                    pts[i * 2] = cx + (float) Math.cos(a) * s.width() / 2f;
                    pts[i * 2 + 1] = cy + (float) Math.sin(a) * s.height() / 2f;
                }
            }
            default -> {
                float[] rel = s.points();
                pts = new float[rel.length];
                for (int i = 0; i < rel.length; i += 2) {
                    pts[i] = s.x() + rel[i];
                    pts[i + 1] = s.y() + rel[i + 1];
                }
            }
        }
        if (s.rotation() != 0f) {
            // Tiled turns clockwise on screen (y down) about the object's position
            double r = Math.toRadians(s.rotation());
            float cos = (float) Math.cos(r);
            float sin = (float) Math.sin(r);
            for (int i = 0; i < pts.length; i += 2) {
                float dx = pts[i] - s.x();
                float dy = pts[i + 1] - s.y();
                pts[i] = s.x() + dx * cos - dy * sin;
                pts[i + 1] = s.y() + dx * sin + dy * cos;
            }
        }
        return pts;
    }

    /**
     * The outline placed on a cell: Tiled's flips (diagonal first, then horizontal, then vertical) on the tile image,
     * then y turned up. Returns tile pixels from the image's bottom-left.
     */
    static float[] place(Shape s, float tileWidth, float tileHeight, boolean flipH, boolean flipV, boolean flipD) {
        float[] pts = outline(s);
        float[] out = new float[pts.length];
        for (int i = 0; i < pts.length; i += 2) {
            float u = pts[i] / tileWidth;
            float w = pts[i + 1] / tileHeight;   // down
            if (flipD) {
                float t = u;
                u = w;
                w = t;
            }
            if (flipH) {
                u = 1f - u;
            }
            if (flipV) {
                w = 1f - w;
            }
            out[i] = u * tileWidth;
            out[i + 1] = (1f - w) * tileHeight;
        }
        return out;
    }
}
