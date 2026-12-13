package dev.ember2d.kit.procgen.paint;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.RandomXS;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Picks tiles for terrains (F-040), from a Tiled Wang set (corner, edge or mixed; read from the tileset's TSX, which
 * libGDX's loader skips) or from a bitmask table (16-tile {@code wang16} or 47-tile {@code blob47}).
 *
 * <p>Input is a terrain per cell (0 = none; 1.. the painter's {@link #terrains()} in order). For Wang sets a tile
 * corner takes the highest-numbered terrain of the four cells that share it (list higher terrains later: walls over
 * floor), and an edge the terrain of both cells when they agree, else the lower one; then the tile whose Wang id
 * matches is chosen (randomly among variants, by their probabilities). Bitmask tables look at which neighbours have
 * the same terrain. Where nothing matches, the terrain's full tile is used and the pattern is logged once.
 *
 * <p>Usable alone: {@link #autotile} paints a hand-made map's terrain layer.
 */
@PublicApi
public final class TerrainPainter {

    private static final Log LOG = Log.get("procgen");

    /** Wang ids list: top, top-right, right, bottom-right, bottom, bottom-left, left, top-left. */
    private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] DY = {1, 1, 0, -1, -1, -1, 0, 1};

    enum Kind { CORNER, EDGE, MIXED, WANG16, BLOB47 }

    private final Kind kind;
    private final String[] terrains;
    private final String source;
    /** Pattern (8 x 4 bits) to tile choices; for bitmask tables, terrain << 8 | mask. */
    private final IntMap<int[]> tiles = new IntMap<>();
    private final IntMap<float[]> weights = new IntMap<>();
    /** Per terrain: its full tile (pattern all its colour), or -1. */
    private final int[] full;
    private final Set<Integer> reported = new HashSet<>();
    /** F-077: the terrain each of the set's tiles stands for (local tile id to terrain number), for reading maps. */
    private final IntMap<Integer> terrainOfTile = new IntMap<>();

    private TerrainPainter(Kind kind, String[] terrains, String source) {
        this.kind = kind;
        this.terrains = terrains;
        this.source = source;
        full = new int[terrains.length + 1];
        java.util.Arrays.fill(full, -1);
    }

    /** The terrains in order (terrain 1 is the first). */
    public String[] terrains() {
        return terrains.clone();
    }

    /** The terrain number of a name, or 0. */
    public int terrain(String name) {
        for (int i = 0; i < terrains.length; i++) {
            if (terrains[i].equals(name)) {
                return i + 1;
            }
        }
        return 0;
    }

    // ---- reading -------------------------------------------------------------------------------------

    /**
     * A Wang set of a tileset.
     *
     * @param tsx the {@code .tsx} file's text (a {@code text} asset)
     * @throws ProcgenDataException for a missing set or a broken file
     */
    public static TerrainPainter fromWangSet(String tsx, String wangSetName, String file) {
        XmlReader.Element root;
        try {
            root = new XmlReader().parse(tsx);
        } catch (RuntimeException e) {
            throw new ProcgenDataException(file, List.of("not a Tiled tileset: " + e.getMessage()));
        }
        IntMap<Float> probability = new IntMap<>();
        for (XmlReader.Element t : root.getChildrenByName("tile")) {
            probability.put(t.getIntAttribute("id"), t.getFloatAttribute("probability", 1f));
        }
        XmlReader.Element sets = root.getChildByName("wangsets");
        List<String> names = new ArrayList<>();
        if (sets != null) {
            for (XmlReader.Element set : sets.getChildrenByName("wangset")) {
                names.add(set.getAttribute("name", ""));
                if (!wangSetName.equals(set.getAttribute("name", ""))) {
                    continue;
                }
                String type = set.getAttribute("type", "mixed");
                Kind kind = switch (type) {
                    case "corner" -> Kind.CORNER;
                    case "edge" -> Kind.EDGE;
                    default -> Kind.MIXED;
                };
                var colors = set.getChildrenByName("wangcolor");
                String[] terrains = new String[colors.size];
                float[] colorChance = new float[colors.size + 1];
                for (int i = 0; i < colors.size; i++) {
                    terrains[i] = colors.get(i).getAttribute("name", "color" + (i + 1));
                    colorChance[i + 1] = colors.get(i).getFloatAttribute("probability", 1f);
                }
                TerrainPainter p = new TerrainPainter(kind, terrains, file + " wang set \"" + wangSetName + "\"");
                for (XmlReader.Element wt : set.getChildrenByName("wangtile")) {
                    String[] ids = wt.getAttribute("wangid").split(",");
                    int[] c = new int[8];
                    float chance = probability.get(wt.getIntAttribute("tileid"), 1f);
                    for (int i = 0; i < 8 && i < ids.length; i++) {
                        c[i] = Integer.parseInt(ids[i].trim());
                        if (c[i] > 0 && c[i] < colorChance.length) {
                            chance *= colorChance[c[i]];
                        }
                    }
                    p.addTile(p.key(c), wt.getIntAttribute("tileid"), chance);
                    p.terrainOfTile.put(wt.getIntAttribute("tileid"), p.cellTerrain(c));
                }
                for (int t = 1; t <= terrains.length; t++) {
                    int[] same = new int[8];
                    java.util.Arrays.fill(same, t);
                    int[] choice = p.tiles.get(p.key(same));
                    p.full[t] = choice == null ? -1 : choice[0];
                }
                return p;
            }
        }
        throw new ProcgenDataException(file, List.of("no Wang set \"" + wangSetName + "\"; sets: " + names));
    }

    /**
     * A bitmask table:
     * <pre>{"version": 1, "layout": "blob47", "terrain": "wall", "fill": 12,
     *  "tiles": {"0": 12, "255": [20, 21], "31": {"tiles": [5, 6], "weights": [3, 1]}, ...}}</pre>
     * {@code layout} {@code wang16} (keys 0 to 15: N 1, E 2, S 4, W 8 set when that neighbour is the same terrain)
     * or {@code blob47} (keys: N 1, NE 2, E 4, SE 8, S 16, SW 32, W 64, NW 128; a corner counts only with both its
     * edges, which leaves 47 keys). Tile ids are local to the tileset (0 is its first tile).
     *
     * @throws ProcgenDataException listing every problem, missing keys included
     */
    public static TerrainPainter fromBitmaskTable(JsonValue json, String file) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ProcgenDataException(file, List.of("must hold a JSON object"));
        }
        String layout = json.getString("layout", "");
        Kind kind = layout.equals("wang16") ? Kind.WANG16 : layout.equals("blob47") ? Kind.BLOB47 : null;
        if (kind == null) {
            problems.add("layout: \"wang16\" or \"blob47\"");
        }
        String terrain = json.getString("terrain", null);
        if (terrain == null) {
            problems.add("terrain: required, the terrain the table paints");
        }
        TerrainPainter p = new TerrainPainter(kind == null ? Kind.WANG16 : kind,
                new String[] {terrain == null ? "?" : terrain}, file);
        JsonValue table = json.get("tiles");
        if (table == null || !table.isObject()) {
            problems.add("tiles: required, {mask: tile id, [ids] or {tiles, weights}}");
        } else {
            for (JsonValue e = table.child; e != null; e = e.next) {
                int mask;
                try {
                    mask = Integer.parseInt(e.name);
                } catch (NumberFormatException ex) {
                    problems.add("tiles." + e.name + ": the key must be a mask number");
                    continue;
                }
                int[] ids;
                float[] w;
                if (e.isObject()) {
                    ids = e.get("tiles").asIntArray();
                    w = e.has("weights") ? e.get("weights").asFloatArray() : null;
                } else {
                    ids = e.isArray() ? e.asIntArray() : new int[] {e.asInt()};
                    w = null;
                }
                for (int i = 0; i < ids.length; i++) {
                    p.addTile(1 << 8 | mask, ids[i], w == null ? 1f : w[i]);
                    p.terrainOfTile.put(ids[i], 1);
                }
            }
            if (kind != null) {
                List<Integer> missing = new ArrayList<>();
                for (int m : kind == Kind.WANG16 ? wang16Masks() : blob47Masks()) {
                    if (!p.tiles.containsKey(1 << 8 | m)) {
                        missing.add(m);
                    }
                }
                if (!missing.isEmpty() && !json.has("fill")) {
                    problems.add("tiles: " + missing.size() + " mask(s) missing and no \"fill\": " + missing);
                }
            }
        }
        if (json.has("fill")) {
            p.terrainOfTile.put(json.getInt("fill"), 1);
        }
        p.full[1] = json.getInt("fill", p.tiles.containsKey(1 << 8 | (kind == Kind.BLOB47 ? 255 : 15))
                ? p.tiles.get(1 << 8 | (kind == Kind.BLOB47 ? 255 : 15))[0] : -1);
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }
        return p;
    }

    static int[] wang16Masks() {
        int[] m = new int[16];
        for (int i = 0; i < 16; i++) {
            m[i] = i;
        }
        return m;
    }

    /** The 47 reduced 8-neighbour masks. */
    static int[] blob47Masks() {
        Set<Integer> out = new java.util.TreeSet<>();
        for (int raw = 0; raw < 256; raw++) {
            out.add(reduce(raw));
        }
        int[] a = new int[out.size()];
        int i = 0;
        for (int m : out) {
            a[i++] = m;
        }
        return a;
    }

    /** Drops corners without both edges (N 1, NE 2, E 4, SE 8, S 16, SW 32, W 64, NW 128). */
    static int reduce(int m) {
        if ((m & 1) == 0 || (m & 4) == 0) {
            m &= ~2;
        }
        if ((m & 4) == 0 || (m & 16) == 0) {
            m &= ~8;
        }
        if ((m & 16) == 0 || (m & 64) == 0) {
            m &= ~32;
        }
        if ((m & 64) == 0 || (m & 1) == 0) {
            m &= ~128;
        }
        return m;
    }

    /**
     * The terrain a tile of the set stands for (F-077: rooms drawn with a terrain brush are read back as cell kinds):
     * for a bitmask table, its terrain for every tile the table lists; for a Wang set, the cell's own terrain, which
     * the painter's rule makes the highest of the tile's edges (corner sets: the lowest of its corners).
     *
     * @param localId the tile's id in its tileset (global id minus first global id)
     * @return the terrain number (1..), or 0 when the tile is not one of the set's
     */
    public int terrainOfTile(int localId) {
        return terrainOfTile.get(localId, 0);
    }

    /** The terrain of the cell a Wang tile was painted for. */
    private int cellTerrain(int[] colors) {
        int edges = 0;
        int corners = Integer.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            if (i % 2 == 0) {
                edges = Math.max(edges, colors[i]);
            } else if (colors[i] > 0) {
                corners = Math.min(corners, colors[i]);
            }
        }
        if (kind == Kind.CORNER) {
            return corners == Integer.MAX_VALUE ? 0 : corners;
        }
        return edges;
    }

    private void addTile(int key, int tile, float weight) {
        int[] old = tiles.get(key);
        float[] oldW = weights.get(key);
        int n = old == null ? 0 : old.length;
        int[] t = new int[n + 1];
        float[] w = new float[n + 1];
        if (old != null) {
            System.arraycopy(old, 0, t, 0, n);
            System.arraycopy(oldW, 0, w, 0, n);
        }
        t[n] = tile;
        w[n] = weight;
        tiles.put(key, t);
        weights.put(key, w);
    }

    private int key(int[] colors) {
        int k = 0;
        for (int i = 0; i < 8; i++) {
            boolean used = kind == Kind.MIXED || (kind == Kind.CORNER) == (i % 2 == 1);
            k = (k << 4) | (used ? colors[i] & 15 : 0);
        }
        return k;
    }

    // ---- painting ------------------------------------------------------------------------------------

    /**
     * Paints: for each cell with a terrain, a tile id (the tileset's local id plus {@code firstgid}) in {@code out};
     * cells without a terrain get 0.
     *
     * @param terrain a terrain number per cell, row by row from the bottom
     */
    public void paint(int[] terrain, int width, int height, int firstgid, int[] out, RandomXS rng) {
        int[] colors = new int[8];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int t = terrain[y * width + x];
                if (t <= 0) {
                    out[y * width + x] = 0;
                    continue;
                }
                int key;
                if (kind == Kind.WANG16 || kind == Kind.BLOB47) {
                    if (t != 1) {
                        out[y * width + x] = 0;
                        continue;
                    }
                    int m = 0;
                    for (int d = 0; d < 8; d++) {
                        int bit = kind == Kind.WANG16 ? (d % 2 == 0 ? 1 << (d / 2) : 0) : 1 << d;
                        if (bit != 0 && at(terrain, width, height, x + DX[d], y + DY[d], t) == t) {
                            m |= bit;
                        }
                    }
                    key = 1 << 8 | (kind == Kind.BLOB47 ? reduce(m) : m);
                } else {
                    for (int d = 0; d < 8; d++) {
                        if (d % 2 == 1) {   // a corner: the highest of the four cells there
                            int c = t;
                            c = Math.max(c, at(terrain, width, height, x + DX[d], y, t));
                            c = Math.max(c, at(terrain, width, height, x, y + DY[d], t));
                            c = Math.max(c, at(terrain, width, height, x + DX[d], y + DY[d], t));
                            colors[d] = c;
                        } else {   // an edge: shared colour, or the lower
                            int n = at(terrain, width, height, x + DX[d], y + DY[d], t);
                            colors[d] = n <= 0 ? t : Math.min(t, n);
                        }
                    }
                    key = key(colors);
                }
                out[y * width + x] = pick(key, t, rng) + firstgid;
                if (out[y * width + x] < firstgid) {
                    out[y * width + x] = 0;
                }
            }
        }
    }

    /** The terrain at a cell; outside the grid, the given one (edges continue outwards). */
    private static int at(int[] terrain, int width, int height, int x, int y, int outside) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return outside;
        }
        return terrain[y * width + x];
    }

    private int pick(int key, int terrain, RandomXS rng) {
        int[] choice = tiles.get(key);
        if (choice == null) {
            if (reported.add(key)) {
                LOG.warn(source + ": no tile for pattern " + Integer.toHexString(key) + " (terrain "
                        + terrains[Math.min(terrains.length, terrain) - 1] + "); using its full tile");
            }
            return full[terrain];
        }
        if (choice.length == 1) {
            return choice[0];
        }
        float[] w = weights.get(key);
        float total = 0f;
        for (float v : w) {
            total += v;
        }
        float r = rng.nextFloat() * total;
        for (int i = 0; i < choice.length; i++) {
            r -= w[i];
            if (r < 0f) {
                return choice[i];
            }
        }
        return choice[choice.length - 1];
    }

    /**
     * Autotiles a hand-made map: the tile layer {@code terrainLayer} holds one tile per terrain (its tile property
     * {@code terrain} names it); the painted tiles go to the tile layer {@code outLayer} (created if missing), from
     * the tileset whose first global id is {@code firstgid}; the terrain layer is hidden.
     *
     * @throws IllegalArgumentException for a missing terrain layer
     */
    public void autotile(TiledMap map, String terrainLayer, String outLayer, int firstgid, RandomXS rng) {
        MapLayer layer = map.getLayers().get(terrainLayer);
        if (!(layer instanceof TiledMapTileLayer in)) {
            throw new IllegalArgumentException("no tile layer \"" + terrainLayer + "\" to autotile");
        }
        int w = in.getWidth();
        int h = in.getHeight();
        int[] terrain = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                TiledMapTileLayer.Cell cell = in.getCell(x, y);
                Object name = cell == null || cell.getTile() == null ? null
                        : cell.getTile().getProperties().get("terrain");
                terrain[y * w + x] = name == null ? 0 : terrain(name.toString());
            }
        }
        int[] gids = new int[w * h];
        paint(terrain, w, h, firstgid, gids, rng);
        MapLayer existing = map.getLayers().get(outLayer);
        TiledMapTileLayer out;
        if (existing instanceof TiledMapTileLayer t) {
            out = t;
        } else {
            out = new TiledMapTileLayer(w, h, (int) in.getTileWidth(), (int) in.getTileHeight());
            out.setName(outLayer);
            map.getLayers().add(out);
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int gid = gids[y * w + x];
                TiledMapTile tile = gid == 0 ? null : map.getTileSets().getTile(gid);
                if (tile == null) {
                    out.setCell(x, y, null);
                } else {
                    TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                    cell.setTile(tile);
                    out.setCell(x, y, cell);
                }
            }
        }
        in.setVisible(false);
    }
}
