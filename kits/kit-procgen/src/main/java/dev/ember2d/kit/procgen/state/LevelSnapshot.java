package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A generated level as it was generated (F-073): cells with marks, tile layers with their properties, objects with
 * their IDs and properties. A {@link LevelState} keeps one when the game asks, so a save still restores after the
 * game's generator data changed. Run-length encoded in saves.
 */
@PublicApi
public final class LevelSnapshot {

    private final int width;
    private final int height;
    private final int tileSize;
    private final String tiles;
    private final List<String> kinds;
    private final int[] cells;
    private final List<String> markNames = new ArrayList<>();
    private final List<int[]> markCells = new ArrayList<>();
    private final List<String> layerNames = new ArrayList<>();
    private final List<ObjectMap<String, String>> layerProps = new ArrayList<>();
    private final List<int[]> layerGids = new ArrayList<>();
    private final PlacedObjects objects = new PlacedObjects();

    private LevelSnapshot(int width, int height, int tileSize, String tiles, List<String> kinds, int[] cells) {
        this.width = width;
        this.height = height;
        this.tileSize = tileSize;
        this.tiles = tiles;
        this.kinds = Collections.unmodifiableList(new ArrayList<>(kinds));
        this.cells = cells;
    }

    /** A copy of a level's generated data (take it before applying changes). */
    public static LevelSnapshot of(GeneratedLevel level) {
        IntGrid g = level.grid();
        LevelSnapshot s = new LevelSnapshot(g.width(), g.height(), level.tileSize(), level.tilesId(),
                level.kinds().names(), g.cells().clone());
        List<String> names = new ArrayList<>();
        for (String m : g.markNames()) {
            names.add(m);
        }
        Collections.sort(names);
        for (String m : names) {
            GridPoint2 p = g.mark(m);
            s.markNames.add(m);
            s.markCells.add(new int[] {p.x, p.y});
        }
        for (TileLayers.Layer l : level.layers().all()) {
            s.layerNames.add(l.name);
            s.layerProps.add(new ObjectMap<>(l.properties));
            int[] gids = new int[g.width() * g.height()];
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    gids[y * g.width() + x] = l.get(x, y);
                }
            }
            s.layerGids.add(gids);
        }
        s.objects.copyFrom(level.objects());
        return s;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int tileSize() {
        return tileSize;
    }

    /** The tile source map's asset ID, or null. */
    public String tiles() {
        return tiles;
    }

    /** The cell kind names, in ID order. */
    public List<String> kinds() {
        return kinds;
    }

    /** A new grid with the cells and marks. */
    public IntGrid grid() {
        IntGrid g = new IntGrid(width, height);
        System.arraycopy(cells, 0, g.cells(), 0, cells.length);
        for (int i = 0; i < markNames.size(); i++) {
            g.mark(markNames.get(i), markCells.get(i)[0], markCells.get(i)[1]);
        }
        return g;
    }

    /** New tile layers with the painted tiles and layer properties. */
    public TileLayers layers() {
        TileLayers out = new TileLayers(width, height);
        for (int i = 0; i < layerNames.size(); i++) {
            TileLayers.Layer l = out.layer(layerNames.get(i));
            l.properties.putAll(layerProps.get(i));
            int[] gids = layerGids.get(i);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    l.set(x, y, gids[y * width + x]);
                }
            }
        }
        return out;
    }

    /** New copies of the objects, with their IDs and properties. */
    public PlacedObjects objects() {
        PlacedObjects out = new PlacedObjects();
        out.copyFrom(objects);
        return out;
    }

    // ---- save format ----------------------------------------------------------------------------------------

    void write(SaveData out) {
        out.set("w", width).set("h", height).set("tileSize", tileSize);
        if (tiles != null) {
            out.set("tiles", tiles);
        }
        out.set("kinds", String.join("\n", kinds));
        out.set("grid", runLength(cells));
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < markNames.size(); i++) {
            if (i > 0) {
                marks.append(';');
            }
            marks.append(Text.escape(markNames.get(i))).append(':').append(markCells.get(i)[0]).append(',')
                    .append(markCells.get(i)[1]);
        }
        out.set("marks", marks.toString());
        List<SaveData> layers = out.list("layers");
        for (int i = 0; i < layerNames.size(); i++) {
            SaveData l = new SaveData();
            l.set("name", layerNames.get(i));
            SaveData props = l.child("props");
            for (ObjectMap.Entry<String, String> e : layerProps.get(i).entries()) {
                props.set(e.key, e.value);
            }
            l.set("gids", runLength(layerGids.get(i)));
            layers.add(l);
        }
        List<SaveData> list = out.list("objects");
        for (PlacedObjects.PlacedObject o : objects.all()) {
            SaveData d = new SaveData();
            d.set("type", o.type);
            if (o.genId != null) {
                d.set("genId", o.genId);
            }
            if (o.layer != null) {
                d.set("layer", o.layer);
            }
            if (o.name != null) {
                d.set("name", o.name);
            }
            d.set("x", o.x).set("y", o.y);
            if (o.width != 0f || o.height != 0f) {
                d.set("w", o.width).set("h", o.height);
            }
            Text.writeProperties(o.properties, d.list("props"));
            list.add(d);
        }
    }

    static LevelSnapshot read(SaveData in) {
        int w = in.getInt("w", -1);
        int h = in.getInt("h", -1);
        if (w <= 0 || h <= 0) {
            throw new IllegalArgumentException("snapshot: w and h must be > 0");
        }
        List<String> kinds = new ArrayList<>();
        for (String k : in.getString("kinds", "").split("\n", -1)) {
            kinds.add(k);
        }
        LevelSnapshot s = new LevelSnapshot(w, h, in.getInt("tileSize", 16), in.getString("tiles", null), kinds,
                unRunLength(in.getString("grid", ""), w * h, "snapshot grid"));
        String marks = in.getString("marks", "");
        if (!marks.isEmpty()) {
            for (String m : marks.split(";")) {
                int colon = m.lastIndexOf(':');
                int comma = m.lastIndexOf(',');
                if (colon < 0 || comma < colon) {
                    throw new IllegalArgumentException("snapshot marks: \"name:x,y\" expected (was " + m + ")");
                }
                s.markNames.add(Text.unescape(m.substring(0, colon)));
                s.markCells.add(new int[] {Text.parseInt(m.substring(colon + 1, comma), "snapshot marks"),
                        Text.parseInt(m.substring(comma + 1), "snapshot marks")});
            }
        }
        for (SaveData l : in.list("layers")) {
            s.layerNames.add(l.getString("name", "?"));
            ObjectMap<String, String> props = new ObjectMap<>();
            SaveData p = l.child("props");
            for (String key : p.keys()) {
                props.put(key, p.getString(key, ""));
            }
            s.layerProps.add(props);
            s.layerGids.add(unRunLength(l.getString("gids", ""), w * h, "snapshot layer " + l.getString("name", "?")));
        }
        for (SaveData d : in.list("objects")) {
            PlacedObjects.PlacedObject o = s.objects.add(d.getString("type", "?"), d.getFloat("x", 0f),
                    d.getFloat("y", 0f));
            o.genId = d.getString("genId", null);
            String layer = d.getString("layer", null);
            if (layer != null) {
                o.layer = layer;
            }
            o.name = d.getString("name", null);
            o.width = d.getFloat("w", 0f);
            o.height = d.getFloat("h", 0f);
            Text.readProperties(d.list("props"), o.properties);
        }
        return s;
    }

    /** "count*value" runs, or "value" for a run of one, comma separated. */
    static String runLength(int[] values) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < values.length) {
            int v = values[i];
            int j = i + 1;
            while (j < values.length && values[j] == v) {
                j++;
            }
            if (out.length() > 0) {
                out.append(',');
            }
            if (j - i > 1) {
                out.append(j - i).append('*');
            }
            out.append(v);
            i = j;
        }
        return out.toString();
    }

    static int[] unRunLength(String text, int size, String where) {
        int[] out = new int[size];
        int at = 0;
        if (!text.isEmpty()) {
            for (String run : text.split(",")) {
                int star = run.indexOf('*');
                int count = star < 0 ? 1 : Text.parseInt(run.substring(0, star), where);
                int value = Text.parseInt(star < 0 ? run : run.substring(star + 1), where);
                if (count < 1 || at + count > size) {
                    throw new IllegalArgumentException(where + ": more cells than " + size);
                }
                for (int k = 0; k < count; k++) {
                    out[at++] = value;
                }
            }
        }
        if (at != size) {
            throw new IllegalArgumentException(where + ": " + at + " cells, " + size + " expected");
        }
        return out;
    }
}
