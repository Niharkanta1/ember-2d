package dev.ember2d.editor.map;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * A Tiled map (TMX or TMJ) and its external tilesets (TSX or TSJ) opened for editing (F-056). The files are kept as
 * trees that write back every element, attribute and key unchanged ({@link XmlTree}, {@link JsonTree}); tile layer
 * data is decoded into global ids (flip bits included) and encoded again, in the layer's own encoding, only for
 * layers that changed. {@link #check()} is the round-trip gate: a map opens for editing only if writing it without
 * edits gives the same file (formatting aside). No GL, no libGDX.
 */
final class MapDocument {

    /** The kinds of Tiled layer. */
    enum LayerKind { TILES, OBJECTS, IMAGE, GROUP }

    /** A tile layer: its path ("ground" or "bg/far") and size in tiles. */
    record TileLayerRef(String path, int width, int height) {
    }

    /** The gate's verdict: safe to edit, or the reasons it is not. */
    record RoundTrip(boolean safe, List<String> reasons) {
    }

    /**
     * A layer as listed in the Layers panel. {@code renderLayer} is the layer's own property (null when not set);
     * {@code effectiveRenderLayer} resolves group inheritance and the default ({@code world}); effective parallax
     * multiplies in the groups' factors, as Tiled does.
     */
    record LayerInfo(String path, String name, LayerKind kind, int depth, int id, boolean visible, String renderLayer,
                     String effectiveRenderLayer, float parallaxX, float parallaxY, float offsetX, float offsetY,
                     float opacity, String tint, float effectiveParallaxX, float effectiveParallaxY) {
    }

    /**
     * A tileset of the map. {@code file} is the external TSX/TSJ (null when embedded); {@code image} is the image
     * file (null for image-collection tilesets).
     */
    record Tileset(int index, int firstGid, String name, Path file, int tileWidth, int tileHeight, int columns,
                   int tileCount, int margin, int spacing, Path image, int imageWidth, int imageHeight) {
        boolean contains(int gid) {
            int id = gid & TilePaint.GID_MASK;
            return id >= firstGid && id < firstGid + tileCount;
        }
    }

    /** One undoable change; {@link MapHistory} keeps them. */
    interface Change {
        String label();

        void apply(MapDocument document, boolean undo);
    }

    /** Tile edits on one layer: indices with their old and new gids. */
    record TileChange(String label, Grid grid, int[] indices, int[] before, int[] after) implements Change {
        @Override
        public void apply(MapDocument document, boolean undo) {
            int[] values = undo ? before : after;
            for (int i = 0; i < indices.length; i++) {
                grid.gids[indices[i]] = values[i];
            }
            grid.dirty = true;
            document.version++;
        }
    }

    /** A structural change: the whole map tree (or one external tileset) before and after. */
    record SnapshotChange(String label, Path tilesetFile, Object before, Object after) implements Change {
        @Override
        public void apply(MapDocument document, boolean undo) {
            Object state = undo ? before : after;
            if (tilesetFile == null) {
                document.root = copy(state);
                document.readTilesets();
            } else {
                document.tilesetRoots.put(tilesetFile, copy(state));
            }
            document.version++;
            document.structure++;
        }
    }

    /** A tile layer's data: gids plus how the file stores them. Shared between tree copies. */
    static final class Grid {
        final int width;
        final int height;
        final int[] gids;
        final String encoding;      // "csv" or "base64"
        final String compression;   // null, "zlib" or "gzip"
        final Object original;      // the data as read: TMX text, or the TMJ data node
        boolean dirty;

        Grid(int width, int height, int[] gids, String encoding, String compression, Object original) {
            this.width = width;
            this.height = height;
            this.gids = gids;
            this.encoding = encoding;
            this.compression = compression;
            this.original = original;
        }
    }

    static final String RENDER_LAYER = "renderLayer";
    static final String DEFAULT_RENDER_LAYER = "world";
    static final String COLLISION_LAYER = "collision";

    private final Path file;
    private final boolean json;
    private final String loadedText;
    private Object root;
    private final Map<Path, Object> tilesetRoots = new LinkedHashMap<>();
    private final Map<Path, String> savedTilesetText = new LinkedHashMap<>();
    /** Each file's line ending (LF or CRLF), kept on save. */
    private final Map<Path, String> newlines = new LinkedHashMap<>();
    private final List<Tileset> tilesets = new ArrayList<>();
    private final List<String> loadReasons = new ArrayList<>();
    /** Grows with every change; views redraw when it moves. */
    int version;
    /** Grows with every change that is not a tile edit (layers, properties, tilesets, size). */
    int structure;

    private MapDocument(Path file, boolean json, String text, Object root) {
        this.file = file;
        this.json = json;
        this.loadedText = text;
        this.root = root;
    }

    /** Loads a {@code .tmx} or {@code .tmj} map and its external tilesets. A parse error names the file and line. */
    static MapDocument load(Path mapFile) throws IOException {
        String text = Files.readString(mapFile, StandardCharsets.UTF_8);
        boolean json = isJson(mapFile);
        Object root = json ? JsonTree.parse(text, mapFile.toString()) : XmlTree.parse(text, mapFile.toString());
        MapDocument doc = new MapDocument(mapFile, json, text, root);
        doc.newlines.put(mapFile, newline(text));
        doc.checkFeatures();
        doc.readTilesets();
        doc.decodeLayers();
        return doc;
    }

    static boolean isJson(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".tmj") || name.endsWith(".tsj") || name.endsWith(".json");
    }

    Path file() {
        return file;
    }

    boolean json() {
        return json;
    }

    // ------------------------------------------------------------------ map attributes

    int width() {
        return mapInt("width", 0);
    }

    int height() {
        return mapInt("height", 0);
    }

    int tileWidth() {
        return mapInt("tilewidth", 0);
    }

    int tileHeight() {
        return mapInt("tileheight", 0);
    }

    private int mapInt(String key, int fallback) {
        String v = attr(root, key);
        return v == null ? fallback : (int) Double.parseDouble(v);
    }

    // ------------------------------------------------------------------ gate

    /** Writes the map and its tilesets without edits (every layer re-encoded) and compares them with the files. */
    RoundTrip check() {
        List<String> reasons = new ArrayList<>(loadReasons);
        if (reasons.isEmpty()) {
            try {
                String written = serializeMap(true);
                compare(loadedText, written, file.getFileName().toString(), reasons);
                for (Map.Entry<Path, Object> ts : tilesetRoots.entrySet()) {
                    String original = Files.readString(ts.getKey(), StandardCharsets.UTF_8);
                    compare(original, serialize(ts.getKey(), ts.getValue()), ts.getKey().getFileName().toString(),
                            reasons);
                }
            } catch (IOException | RuntimeException e) {
                reasons.add("the editor could not write it back: " + e.getMessage());
            }
        }
        return new RoundTrip(reasons.isEmpty(), List.copyOf(reasons));
    }

    private void compare(String original, String written, String name, List<String> reasons) throws IOException {
        List<String> found = new ArrayList<>();
        if (json) {
            compareJson(JsonTree.parse(original, name), JsonTree.parse(written, name), name, found);
        } else {
            compareXml(XmlTree.parse(original, name), XmlTree.parse(written, name), name, found);
        }
        for (String f : found) {
            reasons.add(f);
            if (reasons.size() >= 10) {
                return;
            }
        }
    }

    private static void compareXml(XmlTree.Element a, XmlTree.Element b, String where, List<String> out)
            throws IOException {
        String here = where + "/" + a.name;
        if (!a.name.equals(b.name)) {
            out.add(here + ": element written as " + b.name);
            return;
        }
        if (!new ArrayList<>(a.attrs.entrySet()).equals(new ArrayList<>(b.attrs.entrySet()))) {
            out.add(here + ": attributes differ");
        }
        if (a.name.equals("data") && a.elements().isEmpty() && b.elements().isEmpty()) {
            String enc = a.attr("encoding");
            if (enc != null) {
                if (!Arrays.equals(decodeAny(a.text(), enc, a.attr("compression")),
                        decodeAny(b.text(), enc, b.attr("compression")))) {
                    out.add(here + ": tile data differs");
                }
                return;
            }
        }
        List<Object> ca = significant(a.children);
        List<Object> cb = significant(b.children);
        if (ca.size() != cb.size()) {
            out.add(here + ": children differ");
            return;
        }
        for (int i = 0; i < ca.size(); i++) {
            Object x = ca.get(i);
            Object y = cb.get(i);
            if (x instanceof XmlTree.Element ex && y instanceof XmlTree.Element ey) {
                compareXml(ex, ey, here, out);
            } else if (!Objects.equals(x, y)) {
                out.add(here + ": content differs");
            }
        }
    }

    private static List<Object> significant(List<Object> children) {
        List<Object> out = new ArrayList<>();
        for (Object c : children) {
            if (c instanceof String s) {
                if (!s.isBlank()) {
                    out.add(s.strip());
                }
            } else {
                out.add(c);
            }
        }
        return out;
    }

    private static int[] decodeAny(String text, String encoding, String compression) throws IOException {
        if ("csv".equals(encoding)) {
            String[] parts = text.trim().isEmpty() ? new String[0] : text.split(",");
            int[] out = new int[parts.length];
            for (int i = 0; i < parts.length; i++) {
                out[i] = (int) Long.parseLong(parts[i].trim());
            }
            return out;
        }
        return TileData.decodeBase64(text, compression, countOf(text, compression));
    }

    private static int countOf(String text, String compression) throws IOException {
        // the decoded length in tiles, whatever the compression
        byte[] raw = java.util.Base64.getDecoder().decode(text.trim());
        if (compression == null || compression.isEmpty()) {
            return raw.length / 4;
        }
        try (java.io.InputStream in = compression.equals("gzip")
                ? new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(raw))
                : new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(raw))) {
            return in.readAllBytes().length / 4;
        }
    }

    private static void compareJson(JsonTree.Node a, JsonTree.Node b, String where, List<String> out)
            throws IOException {
        if (a.type != b.type) {
            out.add(where + ": value written as " + b.type);
            return;
        }
        if (a.type == JsonTree.Type.OBJECT) {
            if (!new ArrayList<>(a.fields.keySet()).equals(new ArrayList<>(b.fields.keySet()))) {
                out.add(where + ": keys differ");
                return;
            }
            boolean tileLayer = "tilelayer".equals(a.string("type", null));
            for (String key : a.fields.keySet()) {
                if (tileLayer && key.equals("data")) {
                    int[] da = jsonData(a);
                    int[] db = jsonData(b);
                    if (!Arrays.equals(da, db)) {
                        out.add(where + "/data: tile data differs");
                    }
                } else {
                    compareJson(a.get(key), b.get(key), where + "/" + key, out);
                }
            }
        } else if (a.type == JsonTree.Type.ARRAY) {
            if (a.items.size() != b.items.size()) {
                out.add(where + ": array length differs");
                return;
            }
            for (int i = 0; i < a.items.size(); i++) {
                compareJson(a.items.get(i), b.items.get(i), where + "[" + i + "]", out);
            }
        } else if (!a.sameAs(b)) {
            out.add(where + ": value differs");
        }
    }

    private static int[] jsonData(JsonTree.Node layer) throws IOException {
        JsonTree.Node data = layer.get("data");
        if (data == null) {
            return new int[0];
        }
        if (data.type == JsonTree.Type.ARRAY) {
            int[] out = new int[data.items.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = (int) Long.parseLong(data.items.get(i).text);
            }
            return out;
        }
        String compression = layer.string("compression", null);
        return TileData.decodeBase64(data.text, compression, countOf(data.text, compression));
    }

    // ------------------------------------------------------------------ load

    private void checkFeatures() {
        String orientation = attr(root, "orientation");
        if (orientation != null && !orientation.equals("orthogonal")) {
            loadReasons.add(orientation + " maps are not supported by the editor");
        }
        String infinite = attr(root, "infinite");
        if (infinite != null && (infinite.equals("1") || infinite.equals("true"))) {
            loadReasons.add("infinite maps are not supported by the editor");
        }
    }

    void readTilesets() {
        tilesets.clear();
        List<Object> nodes = tilesetNodes();
        for (int i = 0; i < nodes.size(); i++) {
            Object n = nodes.get(i);
            int firstGid = (int) Double.parseDouble(Objects.requireNonNullElse(attr(n, "firstgid"), "1"));
            String source = attr(n, "source");
            Object ts = n;
            Path tsFile = null;
            if (source != null) {
                tsFile = file.resolveSibling(source).normalize();
                ts = tilesetRoots.get(tsFile);
                if (ts == null) {
                    try {
                        String text = Files.readString(tsFile, StandardCharsets.UTF_8);
                        ts = isJson(tsFile) != json ? null
                                : json ? JsonTree.parse(text, tsFile.toString()) : XmlTree.parse(text, tsFile.toString());
                        if (ts == null) {
                            loadReasons.add("tileset " + source + " is in another format than the map");
                            continue;
                        }
                        tilesetRoots.put(tsFile, ts);
                        newlines.put(tsFile, newline(text));
                        savedTilesetText.put(tsFile, serialize(tsFile, ts));
                    } catch (IOException e) {
                        loadReasons.add("tileset " + source + " cannot be read: " + e.getMessage());
                        continue;
                    }
                }
            }
            tilesets.add(tileset(i, firstGid, tsFile, ts));
        }
    }

    private Tileset tileset(int index, int firstGid, Path tsFile, Object ts) {
        Path base = tsFile != null ? tsFile : file;
        Path image = null;
        int iw = 0;
        int ih = 0;
        if (ts instanceof XmlTree.Element e) {
            XmlTree.Element img = e.child("image");
            if (img != null) {
                image = base.resolveSibling(img.attrOr("source", "")).normalize();
                iw = parseInt(img.attr("width"), 0);
                ih = parseInt(img.attr("height"), 0);
            }
        } else {
            JsonTree.Node n = (JsonTree.Node) ts;
            String src = n.string("image", null);
            if (src != null) {
                image = base.resolveSibling(src).normalize();
                iw = (int) n.number("imagewidth", 0);
                ih = (int) n.number("imageheight", 0);
            }
        }
        return new Tileset(index, firstGid, Objects.requireNonNullElse(attr(ts, "name"), ""), tsFile,
                parseInt(attr(ts, "tilewidth"), 0), parseInt(attr(ts, "tileheight"), 0),
                parseInt(attr(ts, "columns"), 0), parseInt(attr(ts, "tilecount"), 0),
                parseInt(attr(ts, "margin"), 0), parseInt(attr(ts, "spacing"), 0), image, iw, ih);
    }

    private static int parseInt(String s, int fallback) {
        return s == null ? fallback : (int) Double.parseDouble(s);
    }

    private List<Object> tilesetNodes() {
        List<Object> out = new ArrayList<>();
        if (root instanceof XmlTree.Element e) {
            for (XmlTree.Element c : e.elements()) {
                if (c.name.equals("tileset")) {
                    out.add(c);
                }
            }
        } else {
            JsonTree.Node arr = ((JsonTree.Node) root).get("tilesets");
            if (arr != null && arr.items != null) {
                out.addAll(arr.items);
            }
        }
        return out;
    }

    private void decodeLayers() {
        for (Object layer : allLayers(root)) {
            if (kind(layer) != LayerKind.TILES) {
                continue;
            }
            String name = name(layer);
            int w = parseInt(attr(layer, "width"), width());
            int h = parseInt(attr(layer, "height"), height());
            try {
                if (layer instanceof XmlTree.Element e) {
                    XmlTree.Element data = e.child("data");
                    if (data == null) {
                        loadReasons.add("layer " + name + " has no data");
                        continue;
                    }
                    if (!data.elements().isEmpty()) {
                        boolean chunks = data.child("chunk") != null;
                        loadReasons.add("layer " + name + (chunks ? " uses chunks (infinite map)"
                                : " uses Tiled's old XML tile format; save it in Tiled with CSV first"));
                        continue;
                    }
                    String enc = data.attr("encoding");
                    String comp = data.attr("compression");
                    if (!TileData.writable(enc, comp)) {
                        loadReasons.add("layer " + name + " uses "
                                + (comp != null ? comp + " compression" : "encoding " + enc) + ", which the editor cannot write");
                        continue;
                    }
                    int[] gids = enc.equals("csv") ? TileData.decodeCsv(data.text(), w * h)
                            : TileData.decodeBase64(data.text(), comp, w * h);
                    e.userData = new Grid(w, h, gids, enc, comp, data.text());
                } else {
                    JsonTree.Node n = (JsonTree.Node) layer;
                    if (n.get("chunks") != null) {
                        loadReasons.add("layer " + name + " uses chunks (infinite map)");
                        continue;
                    }
                    String enc = n.string("encoding", "csv");
                    String comp = n.string("compression", null);
                    if (comp != null && comp.isEmpty()) {
                        comp = null;
                    }
                    if (!TileData.writable(enc, comp)) {
                        loadReasons.add("layer " + name + " uses " + (comp != null ? comp + " compression"
                                : "encoding " + enc) + ", which the editor cannot write");
                        continue;
                    }
                    JsonTree.Node data = n.get("data");
                    int[] gids;
                    if (enc.equals("csv")) {
                        gids = new int[w * h];
                        if (data == null || data.items == null || data.items.size() != w * h) {
                            throw new IOException("data does not match the layer size");
                        }
                        for (int i = 0; i < gids.length; i++) {
                            gids[i] = (int) Long.parseLong(data.items.get(i).text);
                        }
                    } else {
                        gids = TileData.decodeBase64(data.text, comp, w * h);
                    }
                    n.userData = new Grid(w, h, gids, enc, comp, data);
                    n.fields.put("data", JsonTree.Node.string(""));   // the grid holds the data; snapshots stay small
                }
            } catch (IOException | RuntimeException ex) {
                loadReasons.add("layer " + name + ": " + ex.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ layers (generic over TMX and TMJ)

    /** Every layer in file order, groups before their children. */
    List<Object> allLayers(Object parent) {
        List<Object> out = new ArrayList<>();
        for (Object l : childLayers(parent)) {
            out.add(l);
            if (kind(l) == LayerKind.GROUP) {
                out.addAll(allLayers(l));
            }
        }
        return out;
    }

    Object root() {
        return root;
    }

    /** The layers directly under the map or a group. */
    List<Object> childLayers(Object parent) {
        List<Object> out = new ArrayList<>();
        if (parent instanceof XmlTree.Element e) {
            for (XmlTree.Element c : e.elements()) {
                if (kindOf(c.name) != null) {
                    out.add(c);
                }
            }
        } else {
            JsonTree.Node arr = ((JsonTree.Node) parent).get("layers");
            if (arr != null && arr.items != null) {
                out.addAll(arr.items);
            }
        }
        return out;
    }

    private static LayerKind kindOf(String tmxName) {
        return switch (tmxName) {
            case "layer" -> LayerKind.TILES;
            case "objectgroup" -> LayerKind.OBJECTS;
            case "imagelayer" -> LayerKind.IMAGE;
            case "group" -> LayerKind.GROUP;
            default -> null;
        };
    }

    LayerKind kind(Object layer) {
        if (layer instanceof XmlTree.Element e) {
            return kindOf(e.name);
        }
        return switch (((JsonTree.Node) layer).string("type", "")) {
            case "tilelayer" -> LayerKind.TILES;
            case "objectgroup" -> LayerKind.OBJECTS;
            case "imagelayer" -> LayerKind.IMAGE;
            case "group" -> LayerKind.GROUP;
            default -> null;
        };
    }

    String name(Object layer) {
        return Objects.requireNonNullElse(attr(layer, "name"), "");
    }

    /** An attribute (TMX) or a scalar key (TMJ) as text; null when absent. */
    static String attr(Object node, String key) {
        if (node instanceof XmlTree.Element e) {
            return e.attr(key);
        }
        JsonTree.Node n = ((JsonTree.Node) node).get(key);
        return n == null ? null : n.text;
    }

    /**
     * Sets an attribute (TMX) or key (TMJ); null removes it. {@code type} says how TMJ stores it: "string",
     * "number" or "bool" (TMX stores bools as 1/0).
     */
    static void setAttr(Object node, String key, String value, String type) {
        if (node instanceof XmlTree.Element e) {
            if (value != null && type.equals("bool")) {
                value = Boolean.parseBoolean(value) || value.equals("1") ? "1" : "0";
            }
            e.attr(key, value);
            return;
        }
        JsonTree.Node n = (JsonTree.Node) node;
        if (value == null) {
            n.put(key, null);
            return;
        }
        JsonTree.Node v = switch (type) {
            case "number" -> JsonTree.Node.number(value);
            case "bool" -> JsonTree.Node.bool(Boolean.parseBoolean(value) || value.equals("1"));
            default -> JsonTree.Node.string(value);
        };
        JsonTree.Node old = n.get(key);
        if (old != null && old.type == v.type) {
            old.text = v.text;
        } else {
            n.put(key, v);
        }
    }

    /** A custom property's value as text, or null. */
    static String property(Object node, String name) {
        if (node instanceof XmlTree.Element e) {
            XmlTree.Element props = e.child("properties");
            if (props != null) {
                for (XmlTree.Element p : props.elements()) {
                    if (name.equals(p.attr("name"))) {
                        return p.attrOr("value", p.text());
                    }
                }
            }
            return null;
        }
        JsonTree.Node props = ((JsonTree.Node) node).get("properties");
        if (props != null && props.items != null) {
            for (JsonTree.Node p : props.items) {
                if (name.equals(p.string("name", null))) {
                    JsonTree.Node v = p.get("value");
                    return v == null ? null : v.text;
                }
            }
        }
        return null;
    }

    /** A custom property's type as Tiled names it ("string" when the file leaves it out), or null. */
    static String propertyType(Object node, String name) {
        if (node instanceof XmlTree.Element e) {
            XmlTree.Element props = e.child("properties");
            if (props != null) {
                for (XmlTree.Element p : props.elements()) {
                    if (name.equals(p.attr("name"))) {
                        return p.attrOr("type", "string");
                    }
                }
            }
            return null;
        }
        JsonTree.Node props = ((JsonTree.Node) node).get("properties");
        if (props != null && props.items != null) {
            for (JsonTree.Node p : props.items) {
                if (name.equals(p.string("name", null))) {
                    return p.string("type", "string");
                }
            }
        }
        return null;
    }

    /** Custom properties in file order: name → value text. */
    static Map<String, String> properties(Object node) {
        Map<String, String> out = new LinkedHashMap<>();
        if (node instanceof XmlTree.Element e) {
            XmlTree.Element props = e.child("properties");
            if (props != null) {
                for (XmlTree.Element p : props.elements()) {
                    out.put(p.attrOr("name", ""), p.attrOr("value", p.text()));
                }
            }
        } else {
            JsonTree.Node props = ((JsonTree.Node) node).get("properties");
            if (props != null && props.items != null) {
                for (JsonTree.Node p : props.items) {
                    JsonTree.Node v = p.get("value");
                    out.put(p.string("name", ""), v == null ? "" : v.text);
                }
            }
        }
        return out;
    }

    /**
     * Sets a custom property ({@code type} "string", "bool", "int", "float"; Tiled leaves the type out for strings in
     * TMX) or removes it (value null). Empty property lists are removed.
     */
    static void setProperty(Object node, String name, String type, String value, int depth) {
        if (node instanceof XmlTree.Element e) {
            XmlTree.Element props = e.child("properties");
            if (value == null) {
                if (props == null) {
                    return;
                }
                for (XmlTree.Element p : props.elements()) {
                    if (name.equals(p.attr("name"))) {
                        props.remove(p);
                    }
                }
                if (props.elements().isEmpty()) {
                    e.remove(props);
                }
                return;
            }
            if (props == null) {
                props = new XmlTree.Element("properties");
                props.created = true;
                e.insert(0, props, depth);   // Tiled writes properties first
            }
            for (XmlTree.Element p : props.elements()) {
                if (name.equals(p.attr("name"))) {
                    p.attr("type", type.equals("string") ? null : type);
                    if (p.attrs.containsKey("value") || p.children.isEmpty()) {
                        p.attr("value", value);
                    } else {
                        p.text(value);
                    }
                    return;
                }
            }
            XmlTree.Element p = new XmlTree.Element("property");
            p.attr("name", name);
            if (!type.equals("string")) {
                p.attr("type", type);
            }
            p.attr("value", value);
            props.insert(Integer.MAX_VALUE, p, depth + 1);
            return;
        }
        JsonTree.Node n = (JsonTree.Node) node;
        JsonTree.Node props = n.get("properties");
        if (value == null) {
            if (props == null) {
                return;
            }
            props.items.removeIf(p -> name.equals(p.string("name", null)));
            if (props.items.isEmpty()) {
                n.put("properties", null);
            }
            return;
        }
        if (props == null) {
            props = JsonTree.Node.array();
            n.put("properties", props);
        }
        JsonTree.Node v = switch (type) {
            case "bool" -> JsonTree.Node.bool(Boolean.parseBoolean(value));
            case "int", "float" -> JsonTree.Node.number(value);
            default -> JsonTree.Node.string(value);
        };
        for (JsonTree.Node p : props.items) {
            if (name.equals(p.string("name", null))) {
                p.put("type", JsonTree.Node.string(type));
                p.put("value", v);
                return;
            }
        }
        JsonTree.Node p = JsonTree.Node.object();
        p.put("name", JsonTree.Node.string(name));
        p.put("type", JsonTree.Node.string(type));
        p.put("value", v);
        props.items.add(p);
    }

    /** The layer at {@code path} ("ground", "front/leaves"), or null. */
    Object layer(String path) {
        Object parent = root;
        Object found = null;
        for (String part : path.split("/", -1)) {
            found = null;
            for (Object l : childLayers(parent)) {
                if (name(l).equals(part)) {
                    found = l;
                    break;
                }
            }
            if (found == null) {
                return null;
            }
            parent = found;
        }
        return found;
    }

    /** The parent (map root or group) of {@code layer}, or null. */
    Object parentOf(Object layer) {
        if (childLayers(root).stream().anyMatch(l -> l == layer)) {
            return root;
        }
        for (Object l : allLayers(root)) {
            if (kind(l) == LayerKind.GROUP && childLayers(l).stream().anyMatch(c -> c == layer)) {
                return l;
            }
        }
        return null;
    }

    String pathOf(Object layer) {
        Object parent = parentOf(layer);
        if (parent == null) {
            return null;
        }
        return parent == root ? name(layer) : pathOf(parent) + "/" + name(layer);
    }

    int depthOf(Object layer) {
        int depth = 0;
        for (Object p = parentOf(layer); p != null && p != root; p = parentOf(p)) {
            depth++;
        }
        return depth;
    }

    /** Every layer, in file order, for the Layers panel. */
    List<LayerInfo> layers() {
        List<LayerInfo> out = new ArrayList<>();
        collect(root, "", 0, DEFAULT_RENDER_LAYER, 1f, 1f, out);
        return out;
    }

    private void collect(Object parent, String prefix, int depth, String inherited, float px, float py,
                         List<LayerInfo> out) {
        for (Object l : childLayers(parent)) {
            String name = name(l);
            String own = property(l, RENDER_LAYER);
            if (own != null && own.isBlank()) {
                own = null;
            }
            String effective = own != null ? own : inherited;
            float x = parseFloat(attr(l, "parallaxx"), 1f);
            float y = parseFloat(attr(l, "parallaxy"), 1f);
            String visible = attr(l, "visible");
            out.add(new LayerInfo(prefix + name, name, kind(l), depth, parseInt(attr(l, "id"), 0),
                    visible == null || visible.equals("1") || visible.equals("true"), own, effective, x, y,
                    parseFloat(attr(l, "offsetx"), 0f), parseFloat(attr(l, "offsety"), 0f),
                    parseFloat(attr(l, "opacity"), 1f), attr(l, "tintcolor"), px * x, py * y));
            if (kind(l) == LayerKind.GROUP) {
                collect(l, prefix + name + "/", depth + 1, effective, px * x, py * y, out);
            }
        }
    }

    static float parseFloat(String s, float fallback) {
        return s == null ? fallback : Float.parseFloat(s);
    }

    /** The tile layers that can be painted (decoded data), in file order. */
    List<TileLayerRef> tileLayers() {
        List<TileLayerRef> out = new ArrayList<>();
        for (Object l : allLayers(root)) {
            if (userData(l) instanceof Grid g) {
                out.add(new TileLayerRef(pathOf(l), g.width, g.height));
            }
        }
        return out;
    }

    static Object userData(Object node) {
        return node instanceof XmlTree.Element e ? e.userData : ((JsonTree.Node) node).userData;
    }

    static void userData(Object node, Object data) {
        if (node instanceof XmlTree.Element e) {
            e.userData = data;
        } else {
            ((JsonTree.Node) node).userData = data;
        }
    }

    Grid grid(TileLayerRef layer) {
        Object l = layer(layer.path());
        if (l == null || !(userData(l) instanceof Grid g)) {
            throw new IllegalArgumentException("No tile layer " + layer.path());
        }
        return g;
    }

    /** The gid at a cell (0 = empty), flip bits included; 0 outside the layer. */
    int gid(TileLayerRef layer, int x, int y) {
        Grid g = grid(layer);
        if (x < 0 || y < 0 || x >= g.width || y >= g.height) {
            return 0;
        }
        return g.gids[y * g.width + x];
    }

    /** A copy of the layer's gids, row by row from the top. */
    int[] gids(TileLayerRef layer) {
        return grid(layer).gids.clone();
    }

    /**
     * Sets gids at cell indices ({@code y * width + x}) and returns the change (only cells that changed), already
     * applied. Out-of-range indices are ignored.
     */
    TileChange setTiles(TileLayerRef layer, int[] indices, int[] gids, String label) {
        Grid g = grid(layer);
        int n = 0;
        int[] idx = new int[indices.length];
        int[] before = new int[indices.length];
        int[] after = new int[indices.length];
        for (int i = 0; i < indices.length; i++) {
            int k = indices[i];
            if (k < 0 || k >= g.gids.length || g.gids[k] == gids[i]) {
                continue;
            }
            idx[n] = k;
            before[n] = g.gids[k];
            after[n] = gids[i];
            n++;
        }
        TileChange change = new TileChange(label, g, Arrays.copyOf(idx, n), Arrays.copyOf(before, n),
                Arrays.copyOf(after, n));
        if (n > 0) {
            change.apply(this, false);
        }
        return change;
    }

    void apply(Change change, boolean undo) {
        change.apply(this, undo);
    }

    /**
     * Runs a structural edit of the map tree and returns it as an undoable change (already applied). Tile grids are
     * shared between snapshots; edits that replace grids create new ones.
     */
    SnapshotChange edit(String label, Runnable mutation) {
        Object before = copy(root);
        mutation.run();
        readTilesets();
        version++;
        structure++;
        return new SnapshotChange(label, null, before, copy(root));
    }

    /** Like {@link #edit} for one external tileset file. */
    SnapshotChange editTileset(String label, Path tilesetFile, Runnable mutation) {
        Object before = copy(tilesetRoots.get(tilesetFile));
        mutation.run();
        version++;
        structure++;
        return new SnapshotChange(label, tilesetFile, before, copy(tilesetRoots.get(tilesetFile)));
    }

    static Object copy(Object tree) {
        return tree instanceof XmlTree.Element e ? e.copy() : ((JsonTree.Node) tree).copy();
    }

    /** The next free layer id, which the caller then uses ({@code nextlayerid} is moved on). */
    int takeLayerId() {
        int next = parseInt(attr(root, "nextlayerid"), 0);
        if (next <= 0) {
            for (Object l : allLayers(root)) {
                next = Math.max(next, parseInt(attr(l, "id"), 0) + 1);
            }
            next = Math.max(next, 1);
        }
        setAttr(root, "nextlayerid", Integer.toString(next + 1), "number");
        return next;
    }

    // ------------------------------------------------------------------ tilesets

    List<Tileset> tilesets() {
        return List.copyOf(tilesets);
    }

    /** The tileset holding a gid (flip bits ignored), or null. */
    Tileset tilesetOf(int gid) {
        Tileset best = null;
        int id = gid & TilePaint.GID_MASK;
        for (Tileset t : tilesets) {
            if (id >= t.firstGid() && (best == null || t.firstGid() > best.firstGid())) {
                best = t;
            }
        }
        return best;
    }

    /** The tileset's tree: the external file's root, or the embedded {@code <tileset>}. */
    Object tilesetNode(Tileset tileset) {
        return tileset.file() != null ? tilesetRoots.get(tileset.file()) : tilesetNodes().get(tileset.index());
    }

    /** How many maps next to this one use the external tileset (this one included). */
    static int mapsUsing(Path tilesetFile, List<Path> maps) {
        int n = 0;
        String name = tilesetFile.getFileName().toString();
        for (Path m : maps) {
            try {
                String text = Files.readString(m, StandardCharsets.UTF_8);
                if (text.contains(name)) {
                    n++;
                }
            } catch (IOException ignored) {
                // unreadable maps are not counted
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ write

    /**
     * The files to save: the map, plus each external tileset that changed since it was loaded or saved. Call
     * {@link #markSaved} after writing them.
     */
    Map<Path, byte[]> write() {
        Map<Path, byte[]> out = new LinkedHashMap<>();
        out.put(file, serializeMap(false).getBytes(StandardCharsets.UTF_8));
        for (Map.Entry<Path, Object> ts : tilesetRoots.entrySet()) {
            String text = serialize(ts.getKey(), ts.getValue());
            if (!text.equals(savedTilesetText.get(ts.getKey()))) {
                out.put(ts.getKey(), text.getBytes(StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    /** The external tilesets whose content changed since load or the last save. */
    List<Path> changedTilesets() {
        List<Path> out = new ArrayList<>();
        for (Map.Entry<Path, Object> ts : tilesetRoots.entrySet()) {
            if (!serialize(ts.getKey(), ts.getValue()).equals(savedTilesetText.get(ts.getKey()))) {
                out.add(ts.getKey());
            }
        }
        return out;
    }

    /** The files from {@link #write} were saved. */
    void markSaved() {
        for (Map.Entry<Path, Object> ts : tilesetRoots.entrySet()) {
            savedTilesetText.put(ts.getKey(), serialize(ts.getKey(), ts.getValue()));
        }
    }

    /** The map as text; {@code all} re-encodes every tile layer (the gate), otherwise only changed ones. */
    String serializeMap(boolean all) {
        Object copy = copy(root);
        for (Object l : allLayers(copy)) {
            if (!(userData(l) instanceof Grid g)) {
                continue;
            }
            if (!(all || g.dirty)) {
                if (l instanceof JsonTree.Node n) {
                    n.fields.put("data", (JsonTree.Node) g.original);
                }
                continue;
            }
            if (l instanceof XmlTree.Element e) {
                XmlTree.Element data = e.child("data");
                String core = g.encoding.equals("csv") ? TileData.encodeCsv(g.gids, g.width)
                        : TileData.encodeBase64(g.gids, g.compression);
                data.text(TileData.keepPadding((String) g.original, core));
            } else {
                JsonTree.Node n = (JsonTree.Node) l;
                JsonTree.Node data;
                if (g.encoding.equals("csv")) {
                    data = JsonTree.Node.array();
                    for (int gid : g.gids) {
                        data.items.add(JsonTree.Node.number(Integer.toUnsignedString(gid)));
                    }
                } else {
                    data = JsonTree.Node.string(TileData.encodeBase64(g.gids, g.compression));
                }
                n.fields.put("data", data);
            }
        }
        return serialize(file, copy);
    }

    private String serialize(Path path, Object tree) {
        String text = serialize(tree);
        return "\r\n".equals(newlines.get(path)) ? text.replace("\n", "\r\n") : text;
    }

    private static String newline(String text) {
        int i = text.indexOf('\n');
        return i > 0 && text.charAt(i - 1) == '\r' ? "\r\n" : "\n";
    }

    static String serialize(Object tree) {
        return tree instanceof XmlTree.Element e ? XmlTree.write(e) : JsonTree.write((JsonTree.Node) tree);
    }
}
