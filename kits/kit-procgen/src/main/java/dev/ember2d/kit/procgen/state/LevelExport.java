package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Generated levels as Tiled map text (F-073, ADR-030 6A) that refers to the project's own tilesets, so the file opens
 * in Tiled and the editor's Map tab with one tileset shared with the project. The map properties record where the
 * level came from ({@code ember.level.source}, {@code .seed}, {@code .attemptSeed}, {@code .checksum},
 * {@code .param.<name>}). Callers write the text to a file (the kits touch no files, rule 11).
 */
@PublicApi
public final class LevelExport {

    /** Map property names. */
    public static final String SOURCE = "ember.level.source";
    public static final String SEED = "ember.level.seed";
    public static final String ATTEMPT_SEED = "ember.level.attemptSeed";
    public static final String CHECKSUM = "ember.level.checksum";
    public static final String PARAM = "ember.level.param.";

    /** One tileset of the tile source map: its first GID and its TSX (or TSJ) path relative to the written file. */
    public record Tileset(int firstGid, String source) {
    }

    private LevelExport() {
    }

    /**
     * The external tilesets of a TMX file's text, their paths rewritten relative to another folder.
     *
     * @param tmxFolder the folder of the TMX file, with forward slashes ("" for the asset root)
     * @param relativeTo the folder the export will be written to, the same way
     * @throws IllegalArgumentException for an embedded tileset (the export only refers to TSX files)
     */
    public static List<Tileset> tilesetsOf(String tmxText, String tmxFolder, String relativeTo) {
        XmlReader.Element map = new XmlReader().parse(tmxText);
        List<Tileset> out = new ArrayList<>();
        for (XmlReader.Element t : map.getChildrenByName("tileset")) {
            String source = t.getAttribute("source", null);
            if (source == null) {
                throw new IllegalArgumentException("tileset \"" + t.getAttribute("name", "?") + "\" is embedded; the "
                        + "export refers to TSX files (save the tileset as a .tsx in Tiled)");
            }
            out.add(new Tileset(t.getIntAttribute("firstgid", 1), relative(join(tmxFolder, source), relativeTo)));
        }
        return out;
    }

    /** The level as TMX text (CSV layers, object groups with points). */
    public static String tmx(GeneratedLevel level, List<Tileset> tilesets, GenParams params) {
        return tmx(level, tilesets, params, Map.of());
    }

    /**
     * {@link #tmx(GeneratedLevel, List, GenParams)} with more map properties after the source ones, in order (F-076:
     * a baked room's {@code tags}, {@code weight}, {@code min}, {@code max}).
     */
    public static String tmx(GeneratedLevel level, List<Tileset> tilesets, GenParams params,
            Map<String, String> extra) {
        int w = level.grid().width();
        int h = level.grid().height();
        int ts = level.tileSize();
        Map<String, List<PlacedObjects.PlacedObject>> groups = groups(level);
        int layerCount = level.layers().all().size + groups.size();
        StringBuilder out = new StringBuilder(1024 + w * h * 4);
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        out.append("<map version=\"1.10\" tiledversion=\"1.11.0\" orientation=\"orthogonal\" renderorder=\"right-down\" ")
                .append("width=\"").append(w).append("\" height=\"").append(h).append("\" tilewidth=\"").append(ts)
                .append("\" tileheight=\"").append(ts).append("\" infinite=\"0\" nextlayerid=\"").append(layerCount + 1)
                .append("\" nextobjectid=\"").append(level.objects().size() + 1).append("\">\n");
        out.append(" <properties>\n");
        for (String[] p : mapProperties(level, params)) {
            out.append("  <property name=\"").append(xml(p[0])).append("\" value=\"").append(xml(p[1]))
                    .append("\"/>\n");
        }
        for (Map.Entry<String, String> e : extra.entrySet()) {
            out.append("  <property name=\"").append(xml(e.getKey())).append("\" value=\"")
                    .append(xml(e.getValue())).append("\"/>\n");
        }
        out.append(" </properties>\n");
        for (Tileset t : tilesets) {
            out.append(" <tileset firstgid=\"").append(t.firstGid()).append("\" source=\"").append(xml(t.source()))
                    .append("\"/>\n");
        }
        int layerId = 1;
        for (TileLayers.Layer l : level.layers().all()) {
            out.append(" <layer id=\"").append(layerId++).append("\" name=\"").append(xml(l.name)).append("\" width=\"")
                    .append(w).append("\" height=\"").append(h).append("\">\n");
            if (l.properties.size > 0) {
                out.append("  <properties>\n");
                for (ObjectMap.Entry<String, String> e : sorted(l.properties)) {
                    out.append("   <property name=\"").append(xml(e.key)).append("\" value=\"").append(xml(e.value))
                            .append("\"/>\n");
                }
                out.append("  </properties>\n");
            }
            out.append("  <data encoding=\"csv\">\n");
            for (int row = 0; row < h; row++) {
                int y = h - 1 - row;   // TMX rows go top down
                for (int x = 0; x < w; x++) {
                    out.append(l.get(x, y));
                    if (x < w - 1 || row < h - 1) {
                        out.append(',');
                    }
                }
                out.append('\n');
            }
            out.append("</data>\n </layer>\n");
        }
        int objectId = 1;
        for (Map.Entry<String, List<PlacedObjects.PlacedObject>> g : groups.entrySet()) {
            out.append(" <objectgroup id=\"").append(layerId++).append("\" name=\"").append(xml(g.getKey()))
                    .append("\">\n");
            if (MapBuilder.MARKERS.equals(g.getKey())) {
                out.append("  <properties>\n   <property name=\"spawn\" type=\"bool\" value=\"false\"/>\n"
                        + "  </properties>\n");
            }
            for (PlacedObjects.PlacedObject o : g.getValue()) {
                out.append("  <object id=\"").append(objectId++).append('"');
                if (o.name != null) {
                    out.append(" name=\"").append(xml(o.name)).append('"');
                }
                boolean sized = o.width != 0f || o.height != 0f;
                out.append(" type=\"").append(xml(o.type)).append("\" x=\"").append(number(o.x * ts)).append("\" y=\"")
                        .append(number((h - o.y - o.height) * ts)).append('"');   // TMX: the top-left corner
                if (sized) {
                    out.append(" width=\"").append(number(o.width * ts)).append("\" height=\"")
                            .append(number(o.height * ts)).append('"');
                }
                out.append(">\n");
                List<String[]> props = objectProperties(o);
                if (!props.isEmpty()) {
                    out.append("   <properties>\n");
                    for (String[] p : props) {
                        out.append("    <property name=\"").append(xml(p[0])).append('"');
                        if (p[1] != null) {
                            out.append(" type=\"").append(p[1]).append('"');
                        }
                        out.append(" value=\"").append(xml(p[2])).append("\"/>\n");
                    }
                    out.append("   </properties>\n");
                }
                out.append(sized ? "" : "   <point/>\n").append("  </object>\n");
            }
            out.append(" </objectgroup>\n");
        }
        out.append("</map>\n");
        return out.toString();
    }

    /**
     * The level as Tiled JSON (TMJ) text, with the same content as {@link #tmx}. A TMJ map refers to JSON tilesets
     * (.tsj), as the libGDX loader and the editor expect.
     *
     * @throws IllegalArgumentException for a .tsx tileset (export TMX, or save the tileset as .tsj in Tiled)
     */
    public static String tmj(GeneratedLevel level, List<Tileset> tilesets, GenParams params) {
        for (Tileset t : tilesets) {
            if (t.source().toLowerCase(Locale.ROOT).endsWith(".tsx")) {
                throw new IllegalArgumentException("tileset " + t.source() + " is a TSX file; a TMJ map refers to TSJ "
                        + "tilesets (export TMX, or save the tileset as .tsj in Tiled)");
            }
        }
        int w = level.grid().width();
        int h = level.grid().height();
        int ts = level.tileSize();
        Map<String, List<PlacedObjects.PlacedObject>> groups = groups(level);
        int layerCount = level.layers().all().size + groups.size();
        StringBuilder out = new StringBuilder(1024 + w * h * 4);
        out.append("{ \"type\": \"map\", \"version\": \"1.10\", \"tiledversion\": \"1.11.0\", ")
                .append("\"orientation\": \"orthogonal\", \"renderorder\": \"right-down\", \"infinite\": false,\n")
                .append("  \"width\": ").append(w).append(", \"height\": ").append(h).append(", \"tilewidth\": ")
                .append(ts).append(", \"tileheight\": ").append(ts).append(", \"nextlayerid\": ").append(layerCount + 1)
                .append(", \"nextobjectid\": ").append(level.objects().size() + 1).append(",\n  \"properties\": [");
        boolean first = true;
        for (String[] p : mapProperties(level, params)) {
            out.append(first ? "\n" : ",\n").append("    { \"name\": ").append(json(p[0]))
                    .append(", \"type\": \"string\", \"value\": ").append(json(p[1])).append(" }");
            first = false;
        }
        out.append(" ],\n  \"tilesets\": [");
        first = true;
        for (Tileset t : tilesets) {
            out.append(first ? "\n" : ",\n").append("    { \"firstgid\": ").append(t.firstGid())
                    .append(", \"source\": ").append(json(t.source())).append(" }");
            first = false;
        }
        out.append(" ],\n  \"layers\": [");
        int layerId = 1;
        first = true;
        for (TileLayers.Layer l : level.layers().all()) {
            out.append(first ? "\n" : ",\n").append("    { \"type\": \"tilelayer\", \"id\": ").append(layerId++)
                    .append(", \"name\": ").append(json(l.name)).append(", \"x\": 0, \"y\": 0, \"width\": ").append(w)
                    .append(", \"height\": ").append(h).append(", \"opacity\": 1, \"visible\": true");
            first = false;
            if (l.properties.size > 0) {
                out.append(", \"properties\": [");
                boolean firstProp = true;
                for (ObjectMap.Entry<String, String> e : sorted(l.properties)) {
                    out.append(firstProp ? "" : ", ").append("{ \"name\": ").append(json(e.key))
                            .append(", \"type\": \"string\", \"value\": ").append(json(e.value)).append(" }");
                    firstProp = false;
                }
                out.append("]");
            }
            out.append(",\n      \"data\": [");
            for (int row = 0; row < h; row++) {
                int y = h - 1 - row;
                for (int x = 0; x < w; x++) {
                    out.append(l.get(x, y));
                    if (x < w - 1 || row < h - 1) {
                        out.append(',');
                    }
                }
            }
            out.append("] }");
        }
        int objectId = 1;
        for (Map.Entry<String, List<PlacedObjects.PlacedObject>> g : groups.entrySet()) {
            out.append(first ? "\n" : ",\n").append("    { \"type\": \"objectgroup\", \"id\": ").append(layerId++)
                    .append(", \"name\": ").append(json(g.getKey()))
                    .append(", \"x\": 0, \"y\": 0, \"opacity\": 1, \"visible\": true, \"draworder\": \"topdown\"");
            first = false;
            if (MapBuilder.MARKERS.equals(g.getKey())) {
                out.append(", \"properties\": [{ \"name\": \"spawn\", \"type\": \"bool\", \"value\": false }]");
            }
            out.append(",\n      \"objects\": [");
            boolean firstObject = true;
            for (PlacedObjects.PlacedObject o : g.getValue()) {
                out.append(firstObject ? "\n" : ",\n").append("        { \"id\": ").append(objectId++)
                        .append(", \"name\": ").append(json(o.name == null ? "" : o.name)).append(", \"type\": ")
                        .append(json(o.type)).append(", \"x\": ").append(number(o.x * ts)).append(", \"y\": ")
                        .append(number((h - o.y - o.height) * ts)).append(", \"width\": ").append(number(o.width * ts))
                        .append(", \"height\": ").append(number(o.height * ts))
                        .append(", \"rotation\": 0, \"visible\": true, \"point\": ")
                        .append(o.width == 0f && o.height == 0f);
                firstObject = false;
                List<String[]> props = objectProperties(o);
                if (!props.isEmpty()) {
                    out.append(", \"properties\": [");
                    boolean firstProp = true;
                    for (String[] p : props) {
                        String type = p[1] == null ? "string" : p[1];
                        String value = "string".equals(type) ? json(p[2]) : p[2];
                        out.append(firstProp ? "" : ", ").append("{ \"name\": ").append(json(p[0]))
                                .append(", \"type\": \"").append(type).append("\", \"value\": ").append(value)
                                .append(" }");
                        firstProp = false;
                    }
                    out.append("]");
                }
                out.append(" }");
            }
            out.append(" ] }");
        }
        out.append(" ]\n}\n");
        return out.toString();
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private static List<String[]> mapProperties(GeneratedLevel level, GenParams params) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[] {SOURCE, level.sourceId()});
        out.add(new String[] {SEED, Hex.of(level.seed())});
        out.add(new String[] {ATTEMPT_SEED, Hex.of(level.attemptSeed())});
        out.add(new String[] {CHECKSUM, Checksum.hex(level.checksum())});
        if (params != null) {
            if (params.depth != 0) {
                out.add(new String[] {PARAM + "depth", Integer.toString(params.depth)});
            }
            if (params.difficulty != 0f) {
                out.add(new String[] {PARAM + "difficulty", number(params.difficulty)});
            }
            for (ObjectMap.Entry<String, String> e : sorted(params.values)) {
                out.add(new String[] {PARAM + e.key, e.value});
            }
        }
        return out;
    }

    /** Object layers in order of first appearance. */
    private static Map<String, List<PlacedObjects.PlacedObject>> groups(GeneratedLevel level) {
        Map<String, List<PlacedObjects.PlacedObject>> out = new LinkedHashMap<>();
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            out.computeIfAbsent(o.layer == null ? "objects" : o.layer, k -> new ArrayList<>()).add(o);
        }
        return out;
    }

    /** {name, Tiled type or null for string, value}: the object's properties sorted by name, then its genId. */
    private static List<String[]> objectProperties(PlacedObjects.PlacedObject o) {
        List<String[]> out = new ArrayList<>();
        for (ObjectMap.Entry<String, Object> e : sorted(o.properties)) {
            Object v = e.value;
            String type = v instanceof Boolean ? "bool" : v instanceof Integer ? "int"
                    : v instanceof Float || v instanceof Double ? "float" : null;
            if (v == null) {
                continue;
            }
            out.add(new String[] {e.key, type, v instanceof Float || v instanceof Double
                    ? number(((Number) v).floatValue()) : String.valueOf(v)});
        }
        if (o.genId != null) {
            out.add(new String[] {"genId", null, o.genId});
        }
        return out;
    }

    private static <V> Array<ObjectMap.Entry<String, V>> sorted(ObjectMap<String, V> map) {
        Array<ObjectMap.Entry<String, V>> out = new Array<>();
        for (ObjectMap.Entry<String, V> e : map.entries()) {
            ObjectMap.Entry<String, V> copy = new ObjectMap.Entry<>();
            copy.key = e.key;
            copy.value = e.value;
            out.add(copy);
        }
        out.sort((a, b) -> a.key.compareTo(b.key));
        return out;
    }

    /** A float as Tiled writes it: no ".0" for whole numbers. */
    static String number(float v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e9f) {
            return Long.toString((long) v);
        }
        return Float.toString(v);
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String json(String s) {
        StringBuilder out = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    /** {@code folder + "/" + path}, with "." and ".." resolved. */
    static String join(String folder, String path) {
        return normalize(folder == null || folder.isEmpty() ? path : folder + "/" + path);
    }

    static String normalize(String path) {
        List<String> parts = new ArrayList<>();
        for (String p : path.replace('\\', '/').split("/")) {
            if (p.isEmpty() || p.equals(".")) {
                continue;
            }
            if (p.equals("..") && !parts.isEmpty() && !parts.get(parts.size() - 1).equals("..")) {
                parts.remove(parts.size() - 1);
            } else {
                parts.add(p);
            }
        }
        return String.join("/", parts);
    }

    /** {@code target} (a path from the asset root) as seen from {@code folder}. */
    static String relative(String target, String folder) {
        String[] t = normalize(target).split("/");
        String f = normalize(folder == null ? "" : folder);
        String[] d = f.isEmpty() ? new String[0] : f.split("/");
        int common = 0;
        while (common < d.length && common < t.length - 1 && d[common].equals(t[common])) {
            common++;
        }
        StringBuilder out = new StringBuilder();
        for (int i = common; i < d.length; i++) {
            out.append("../");
        }
        for (int i = common; i < t.length; i++) {
            out.append(t[i]);
            if (i < t.length - 1) {
                out.append('/');
            }
        }
        return out.toString();
    }
}
