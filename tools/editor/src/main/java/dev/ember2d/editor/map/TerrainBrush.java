package dev.ember2d.editor.map;

import dev.ember2d.editor.autotile.AutotileTableDocument;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The terrain brush (F-057): paints a terrain, not a tile, onto one tile layer with an F-040 bitmask table. It keeps
 * a terrain grid seeded from the layer by reverse lookup (a table tile is terrain 1, an empty cell 0, any other tile
 * {@link #FOREIGN}); painting a cell repaints it and its 8 neighbours, each with the tile {@link TerrainPainter#paint}
 * gives the centre of its 3×3 window, drawn with the cell's own {@link RandomXS} ({@link #seed}). For masks with one
 * tile that is exactly what whole-grid painting gives; with variants it is one of the mask's variants, the same every
 * time for that cell.
 */
final class TerrainBrush {

    /** A cell holding a tile that is not the table's: kept, and "not this terrain" for its neighbours. */
    static final int FOREIGN = -1;

    private final MapDocument doc;
    private final MapDocument.TileLayerRef layer;
    private final TerrainPainter painter;
    private final int firstGid;
    private final Set<Integer> tableGids = new HashSet<>();
    private final String mapName;
    private int[] terrain;
    private int knownVersion = Integer.MIN_VALUE;

    /**
     * @throws IllegalArgumentException when the runtime parser rejects the table
     */
    TerrainBrush(MapDocument doc, MapDocument.TileLayerRef layer, AutotileTableDocument table, int firstGid) {
        this.doc = Objects.requireNonNull(doc, "doc");
        this.layer = Objects.requireNonNull(layer, "layer");
        this.painter = table.painter();
        if (painter == null) {
            throw new IllegalArgumentException("The game will refuse this table: " + String.join("; ",
                    table.problems()));
        }
        this.firstGid = firstGid;
        for (int t : table.allTiles()) {
            tableGids.add(t + firstGid);
        }
        this.mapName = doc.file().getFileName().toString();
    }

    MapDocument.TileLayerRef layer() {
        return layer;
    }

    /** Rebuilds the terrain grid from the layer when the document changed by anything but this brush. */
    private void sync() {
        if (terrain != null && knownVersion == doc.version) {
            return;
        }
        int w = layer.width();
        int h = layer.height();
        terrain = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int gid = doc.gid(layer, x, y) & TilePaint.GID_MASK;
                terrain[y * w + x] = gid == 0 ? 0 : tableGids.contains(gid) ? 1 : FOREIGN;
            }
        }
        knownVersion = doc.version;
    }

    /** 1, 0, or {@link #FOREIGN} at a cell (Tiled coordinates, rows from the top); 0 outside the layer. */
    int terrainAt(int x, int y) {
        sync();
        if (x < 0 || y < 0 || x >= layer.width() || y >= layer.height()) {
            return 0;
        }
        return terrain[y * layer.width() + x];
    }

    /**
     * Turns terrain on or off at a cell (Tiled coordinates) and repaints it and its neighbours. Turning off a cell
     * that is not this terrain does nothing. Returns the change, already applied (empty when nothing changed).
     */
    MapDocument.TileChange paint(int x, int y, boolean on, String label) {
        sync();
        int w = layer.width();
        int h = layer.height();
        if (x < 0 || y < 0 || x >= w || y >= h) {
            return doc.setTiles(layer, new int[0], new int[0], label);
        }
        int at = y * w + x;
        if (on) {
            terrain[at] = 1;
        } else if (terrain[at] == 1) {
            terrain[at] = 0;
        }
        int[] idx = new int[9];
        int[] gids = new int[9];
        int n = 0;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int cx = x + dx;
                int cy = y + dy;
                if (cx < 0 || cy < 0 || cx >= w || cy >= h) {
                    continue;
                }
                int k = cy * w + cx;
                boolean self = dx == 0 && dy == 0;
                if (terrain[k] == 1) {
                    idx[n] = k;
                    gids[n] = tileFor(cx, cy);
                    n++;
                } else if (self && terrain[k] == 0) {
                    idx[n] = k;
                    gids[n] = 0;
                    n++;
                }
            }
        }
        MapDocument.TileChange change = doc.setTiles(layer, java.util.Arrays.copyOf(idx, n),
                java.util.Arrays.copyOf(gids, n), label);
        knownVersion = doc.version;
        return change;
    }

    /** The gid {@code paint} gives the centre of the cell's 3×3 window. */
    private int tileFor(int x, int y) {
        int w = layer.width();
        int h = layer.height();
        int[] window = new int[9];
        for (int r = 0; r < 3; r++) {          // r: window row from the bottom
            for (int c = 0; c < 3; c++) {
                int cx = x + c - 1;
                int cy = y + 1 - r;            // Tiled rows grow downwards
                int t;
                if (cx < 0 || cy < 0 || cx >= w || cy >= h) {
                    t = 1;                     // outside the map: the same terrain, as the runtime does
                } else {
                    t = terrain[cy * w + cx];
                }
                window[r * 3 + c] = t == 1 ? 1 : 0;
            }
        }
        int[] out = new int[9];
        painter.paint(window, 3, 3, firstGid, out, new RandomXS(seed(mapName, layer.path(), x, y)));
        return out[4];
    }

    /** The seed of a cell's variant choice: stable for the map file name, layer path and cell. */
    static long seed(String mapName, String layerPath, int x, int y) {
        long h = 0xcbf29ce484222325L;
        for (byte b : (mapName + "\n" + layerPath).getBytes(StandardCharsets.UTF_8)) {
            h ^= b & 0xFF;
            h *= 0x100000001b3L;
        }
        h ^= ((long) x << 32) ^ (y & 0xFFFFFFFFL);
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }
}
