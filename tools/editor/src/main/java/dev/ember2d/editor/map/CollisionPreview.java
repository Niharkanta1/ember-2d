package dev.ember2d.editor.map;

import java.util.HashMap;
import java.util.Map;

/**
 * The collision the game will build from the map (F-009 {@code TileMap.collision()}), from the document: a cell is
 * solid if a tile in it has {@code solid=true} or lies on the {@code collision} layer, and one-way if a tile has
 * {@code oneWay=true} and the cell is not solid. Every tile layer counts, hidden ones too. The canvas tints these
 * cells.
 */
final class CollisionPreview {

    static final byte NONE = 0;
    static final byte SOLID = 1;
    static final byte ONE_WAY = 2;

    private CollisionPreview() {
    }

    /** One value per cell, row by row from the top. */
    static byte[] of(MapDocument doc) {
        int w = doc.width();
        int h = doc.height();
        byte[] cells = new byte[w * h];
        Map<Integer, Byte> flags = new HashMap<>();
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            String path = ref.path();
            String name = path.substring(path.lastIndexOf('/') + 1);
            boolean collisionLayer = MapDocument.COLLISION_LAYER.equals(name);
            int[] gids = doc.grid(ref).gids;
            int lw = Math.min(w, ref.width());
            int lh = Math.min(h, ref.height());
            for (int y = 0; y < lh; y++) {
                for (int x = 0; x < lw; x++) {
                    int gid = gids[y * ref.width() + x] & TilePaint.GID_MASK;
                    if (gid == 0) {
                        continue;
                    }
                    byte f = flags.computeIfAbsent(gid, g -> flagsOf(doc, g));
                    if (f < 0) {
                        continue;   // no tileset holds the gid: no tile in the game either
                    }
                    int k = y * w + x;
                    if (collisionLayer || f == SOLID) {
                        cells[k] = SOLID;
                    } else if (f == ONE_WAY && cells[k] != SOLID) {
                        cells[k] = ONE_WAY;
                    }
                }
            }
        }
        return cells;
    }

    private static byte flagsOf(MapDocument doc, int gid) {
        MapDocument.Tileset ts = doc.tilesetOf(gid);
        if (ts == null || gid - ts.firstGid() >= ts.tileCount()) {
            return -1;
        }
        int local = gid - ts.firstGid();
        if (TilesetProperties.flag(doc, ts, local, TilesetProperties.SOLID)) {
            return SOLID;
        }
        return TilesetProperties.flag(doc, ts, local, TilesetProperties.ONE_WAY) ? ONE_WAY : NONE;
    }
}
