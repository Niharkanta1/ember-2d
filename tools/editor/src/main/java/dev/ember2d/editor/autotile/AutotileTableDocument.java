package dev.ember2d.editor.autotile;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An F-040 bitmask table ({@code tiles/<id>.autotile.json}) for the editor (F-057). Immutable: every edit returns a
 * new document. Lossless: the file is held as an {@link JsonTree}, so keys the runtime does not use are kept, and an
 * unchanged table writes back the same bytes. Validation is the runtime's own parser,
 * {@link TerrainPainter#fromBitmaskTable}.
 */
public final class AutotileTableDocument {

    /** One tile choice of a mask; the weight is 1 unless the file gives weights. */
    public record WeightedTile(int tile, float weight) {
    }

    private static final Set<String> KNOWN = Set.of("version", "layout", "terrain", "fill", "tiles");

    private final JsonTree.Node root;
    private final String newline;
    private final String source;

    private AutotileTableDocument(JsonTree.Node root, String newline, String source) {
        this.root = root;
        this.newline = newline;
        this.source = source;
    }

    /**
     * Reads a table.
     *
     * @throws IOException when the file cannot be read, is not JSON (the message names the line) or not an object
     */
    public static AutotileTableDocument load(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        return parse(text, file.getFileName().toString());
    }

    static AutotileTableDocument parse(String text, String source) throws IOException {
        JsonTree.Node root = JsonTree.parse(text, source);
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(source + ": a bitmask table must be a JSON object");
        }
        int i = text.indexOf('\n');
        String nl = i > 0 && text.charAt(i - 1) == '\r' ? "\r\n" : "\n";
        return new AutotileTableDocument(root, nl, source);
    }

    /** A new, empty table. */
    public static AutotileTableDocument create(String layout, String terrain, String source) {
        JsonTree.Node root = JsonTree.Node.object();
        root.put("version", JsonTree.Node.number(1));
        root.put("layout", JsonTree.Node.string(layout));
        root.put("terrain", JsonTree.Node.string(terrain));
        root.put("tiles", JsonTree.Node.object());
        return new AutotileTableDocument(root, "\n", source);
    }

    private AutotileTableDocument with(JsonTree.Node newRoot) {
        return new AutotileTableDocument(newRoot, newline, source);
    }

    // ------------------------------------------------------------------ reading

    public String layout() {
        return root.string("layout", "");
    }

    public String terrain() {
        return root.string("terrain", "");
    }

    public int version() {
        return (int) root.number("version", 0);
    }

    /** The fill tile (local id), or null. */
    public Integer fill() {
        JsonTree.Node f = root.get("fill");
        return f == null || f.type != JsonTree.Type.NUMBER ? null : (int) Double.parseDouble(f.text);
    }

    private JsonTree.Node tilesNode() {
        JsonTree.Node t = root.get("tiles");
        return t != null && t.type == JsonTree.Type.OBJECT ? t : null;
    }

    /** The tiles of a mask (empty when unassigned or unreadable). */
    public List<WeightedTile> tiles(int mask) {
        JsonTree.Node t = tilesNode();
        return t == null ? List.of() : read(t.get(Integer.toString(mask)));
    }

    private static List<WeightedTile> read(JsonTree.Node e) {
        List<WeightedTile> out = new ArrayList<>();
        if (e == null) {
            return out;
        }
        try {
            if (e.type == JsonTree.Type.NUMBER) {
                out.add(new WeightedTile((int) Double.parseDouble(e.text), 1f));
            } else if (e.type == JsonTree.Type.ARRAY) {
                for (JsonTree.Node n : e.items) {
                    out.add(new WeightedTile((int) Double.parseDouble(n.text), 1f));
                }
            } else if (e.type == JsonTree.Type.OBJECT) {
                JsonTree.Node ids = e.get("tiles");
                JsonTree.Node w = e.get("weights");
                for (int i = 0; ids != null && ids.items != null && i < ids.items.size(); i++) {
                    float weight = w != null && w.items != null && i < w.items.size()
                            ? Float.parseFloat(w.items.get(i).text) : 1f;
                    out.add(new WeightedTile((int) Double.parseDouble(ids.items.get(i).text), weight));
                }
            }
        } catch (RuntimeException ex) {
            return List.of();
        }
        return out;
    }

    /** Every mask that has an entry (numeric keys only), ascending. */
    public List<Integer> assignedMasks() {
        List<Integer> out = new ArrayList<>();
        JsonTree.Node t = tilesNode();
        if (t != null) {
            for (String key : t.fields.keySet()) {
                try {
                    out.add(Integer.parseInt(key));
                } catch (NumberFormatException ignored) {
                    // reported by the parser
                }
            }
        }
        out.sort(null);
        return out;
    }

    /** The layout's masks that have no tiles. */
    public List<Integer> missingMasks() {
        List<Integer> out = new ArrayList<>();
        for (int m : Masks.of(layout())) {
            if (tiles(m).isEmpty()) {
                out.add(m);
            }
        }
        return out;
    }

    /** The runtime parser's problems; empty when the game accepts the table. */
    public List<String> problems() {
        try {
            TerrainPainter.fromBitmaskTable(runtimeJson(), source);
            return List.of();
        } catch (ProcgenDataException e) {
            return List.copyOf(e.problems());
        } catch (RuntimeException e) {
            return List.of("the runtime cannot read the table: " + e);
        }
    }

    /** The runtime's painter for this table, or null when {@link #problems()} is not empty. */
    public TerrainPainter painter() {
        try {
            return TerrainPainter.fromBitmaskTable(runtimeJson(), source);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private JsonValue runtimeJson() {
        return new JsonReader().parse(JsonTree.write(root));
    }

    /**
     * What the runtime does not check or does not use: unknown keys, a version other than 1, weights that do not
     * match their tiles, and tile ids outside a tileset of {@code tileCount} tiles (pass -1 when unknown).
     */
    public List<String> warnings(int tileCount) {
        List<String> out = new ArrayList<>();
        for (String key : root.fields.keySet()) {
            if (!KNOWN.contains(key)) {
                out.add("\"" + key + "\" is not used by the runtime (kept)");
            }
        }
        if (version() != 1) {
            out.add("version should be 1");
        }
        JsonTree.Node t = tilesNode();
        if (t != null) {
            for (Map.Entry<String, JsonTree.Node> e : t.fields.entrySet()) {
                out.addAll(maskWarnings(e.getKey(), e.getValue(), tileCount));
            }
        }
        Integer fill = fill();
        if (fill != null && tileCount >= 0 && (fill < 0 || fill >= tileCount)) {
            out.add("fill " + fill + " is outside the tileset (" + tileCount + " tiles)");
        }
        return out;
    }

    /** The warnings of one mask (see {@link #warnings}). */
    public List<String> maskWarnings(int mask, int tileCount) {
        JsonTree.Node t = tilesNode();
        JsonTree.Node e = t == null ? null : t.get(Integer.toString(mask));
        return e == null ? List.of() : maskWarnings(Integer.toString(mask), e, tileCount);
    }

    private List<String> maskWarnings(String key, JsonTree.Node e, int tileCount) {
        List<String> out = new ArrayList<>();
        if (e.type == JsonTree.Type.OBJECT) {
            JsonTree.Node ids = e.get("tiles");
            JsonTree.Node w = e.get("weights");
            if (w != null && ids != null && w.items != null && ids.items != null
                    && w.items.size() != ids.items.size()) {
                out.add("mask " + key + ": " + w.items.size() + " weights for " + ids.items.size() + " tiles");
            }
            for (String k : e.fields.keySet()) {
                if (!k.equals("tiles") && !k.equals("weights")) {
                    out.add("mask " + key + ": \"" + k + "\" is not used by the runtime (kept)");
                }
            }
        }
        if (tileCount >= 0) {
            for (WeightedTile wt : read(e)) {
                if (wt.tile() < 0 || wt.tile() >= tileCount) {
                    out.add("mask " + key + ": tile " + wt.tile() + " is outside the tileset (" + tileCount
                            + " tiles)");
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ edits

    /** The mask's tiles replaced (empty removes the entry); keys are then written in mask order. */
    public AutotileTableDocument withTiles(int mask, List<WeightedTile> tiles) {
        JsonTree.Node copy = root.copy();
        JsonTree.Node old = copy.get("tiles");
        Map<Integer, JsonTree.Node> numeric = new java.util.TreeMap<>();
        Map<String, JsonTree.Node> other = new LinkedHashMap<>();
        if (old != null && old.type == JsonTree.Type.OBJECT) {
            for (Map.Entry<String, JsonTree.Node> e : old.fields.entrySet()) {
                try {
                    numeric.put(Integer.parseInt(e.getKey()), e.getValue());
                } catch (NumberFormatException ex) {
                    other.put(e.getKey(), e.getValue());
                }
            }
        }
        if (tiles.isEmpty()) {
            numeric.remove(mask);
        } else if (!read(numeric.get(mask)).equals(tiles)) {
            numeric.put(mask, entry(tiles));
        }
        JsonTree.Node t = JsonTree.Node.object();
        for (Map.Entry<Integer, JsonTree.Node> e : numeric.entrySet()) {
            t.put(Integer.toString(e.getKey()), e.getValue());
        }
        for (Map.Entry<String, JsonTree.Node> e : other.entrySet()) {
            t.put(e.getKey(), e.getValue());
        }
        copy.put("tiles", t);
        return with(copy);
    }

    /** The Autotile tab's Shift+click: the tile added as a variant of weight 1 (unchanged when already there). */
    public AutotileTableDocument withVariant(int mask, int tile) {
        List<WeightedTile> tiles = new ArrayList<>(tiles(mask));
        for (WeightedTile t : tiles) {
            if (t.tile() == tile) {
                return this;
            }
        }
        tiles.add(new WeightedTile(tile, 1f));
        return withTiles(mask, tiles);
    }

    /** One variant's weight changed (at least 0.01; the runtime draws by weight). */
    public AutotileTableDocument withWeight(int mask, int index, float weight) {
        List<WeightedTile> tiles = new ArrayList<>(tiles(mask));
        if (index < 0 || index >= tiles.size()) {
            return this;
        }
        tiles.set(index, new WeightedTile(tiles.get(index).tile(), Math.max(0.01f, weight)));
        return withTiles(mask, tiles);
    }

    /** One variant removed. */
    public AutotileTableDocument withoutVariant(int mask, int index) {
        List<WeightedTile> tiles = new ArrayList<>(tiles(mask));
        if (index < 0 || index >= tiles.size()) {
            return this;
        }
        tiles.remove(index);
        return withTiles(mask, tiles);
    }

    /** One id as a number, equal weights as a list, otherwise {@code {tiles, weights}}. */
    private static JsonTree.Node entry(List<WeightedTile> tiles) {
        if (tiles.size() == 1 && tiles.get(0).weight() == 1f) {
            return JsonTree.Node.number(tiles.get(0).tile());
        }
        boolean equal = tiles.stream().allMatch(t -> t.weight() == 1f);
        JsonTree.Node ids = JsonTree.Node.array();
        for (WeightedTile t : tiles) {
            ids.items.add(JsonTree.Node.number(t.tile()));
        }
        if (equal) {
            return ids;
        }
        JsonTree.Node w = JsonTree.Node.array();
        for (WeightedTile t : tiles) {
            w.items.add(JsonTree.Node.number(format(t.weight())));
        }
        JsonTree.Node o = JsonTree.Node.object();
        o.put("tiles", ids);
        o.put("weights", w);
        return o;
    }

    static String format(float v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        String s = Float.toString(v);
        return s.contains("E") ? new java.math.BigDecimal(v).stripTrailingZeros().toPlainString() : s;
    }

    /** The layout changed; masks the new layout does not have are dropped. */
    public AutotileTableDocument withLayout(String layout) {
        Objects.requireNonNull(layout, "layout");
        if (layout.equals(layout())) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.put("layout", JsonTree.Node.string(layout));
        AutotileTableDocument doc = with(copy);
        Set<Integer> keep = new java.util.HashSet<>();
        for (int m : Masks.of(layout)) {
            keep.add(m);
        }
        for (int m : assignedMasks()) {
            if (!keep.contains(m)) {
                doc = doc.withTiles(m, List.of());
            }
        }
        return doc;
    }

    public AutotileTableDocument withTerrain(String terrain) {
        if (terrain.equals(terrain())) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.put("terrain", JsonTree.Node.string(terrain));
        return with(copy);
    }

    /** Sets or (null) removes {@code fill}; a new key goes before {@code tiles}, as F-040 writes it. */
    public AutotileTableDocument withFill(Integer fill) {
        if (Objects.equals(fill, fill())) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        if (fill == null) {
            copy.put("fill", null);
        } else if (copy.get("fill") != null) {
            copy.put("fill", JsonTree.Node.number(fill));
        } else {
            JsonTree.Node ordered = JsonTree.Node.object();
            for (Map.Entry<String, JsonTree.Node> e : copy.fields.entrySet()) {
                if (e.getKey().equals("tiles")) {
                    ordered.put("fill", JsonTree.Node.number(fill));
                }
                ordered.put(e.getKey(), e.getValue());
            }
            if (ordered.get("fill") == null) {
                ordered.put("fill", JsonTree.Node.number(fill));
            }
            copy = ordered;
        }
        return with(copy);
    }

    // ------------------------------------------------------------------ writing

    /** The file's text: one-space indent, the file's own line endings. */
    public String toJson() {
        String text = JsonTree.write(root);
        return "\r\n".equals(newline) ? text.replace("\n", "\r\n") : text;
    }

    /** Whether two documents write the same text. */
    public boolean sameAs(AutotileTableDocument other) {
        return other != null && root.sameAs(other.root);
    }

    /** Writes through a temporary file in the same folder, then moves it into place. */
    public void save(Path file) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "." + target.getFileName(), ".tmp");
        try {
            Files.writeString(temp, toJson(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** The local tile ids the table uses (every mask and {@code fill}): the terrain's tiles. */
    public Set<Integer> allTiles() {
        Set<Integer> out = new java.util.HashSet<>();
        for (int m : assignedMasks()) {
            for (WeightedTile t : tiles(m)) {
                out.add(t.tile());
            }
        }
        if (fill() != null) {
            out.add(fill());
        }
        return out;
    }
}
