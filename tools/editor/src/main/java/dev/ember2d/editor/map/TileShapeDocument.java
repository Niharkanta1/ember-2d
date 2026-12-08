package dev.ember2d.editor.map;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import dev.ember2d.editor.map.MapDocument.Tileset;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * The per-tile shapes of a tileset (F-067): the objects Tiled keeps in a tile's {@code <objectgroup>} (TSX/TMX) or
 * {@code objectgroup} (TSJ/TMJ), read as {@link Shape}s and written back as Tiled writes them. Objects the editor does
 * not change are left exactly as read; points, text and tile objects are kept but not edited.
 *
 * <p>Uses are read as the runtime reads them: a {@code use} property wins, else the object's type (or Tiled 1.9's
 * {@code class}), and an object with neither counts as collision.
 */
final class TileShapeDocument {

    /** What a shape is for, in the runtime's order. */
    enum Use {
        COLLISION, OCCLUDER, NAV;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Use parse(String s) {
            return switch (s.trim().toLowerCase(Locale.ROOT)) {
                case "collision" -> COLLISION;
                case "occluder" -> OCCLUDER;
                case "nav" -> NAV;
                default -> null;
            };
        }
    }

    /** The kinds of tile object; OTHER (points, text, tile objects) is kept but not edited. */
    enum Kind { RECTANGLE, POLYGON, POLYLINE, ELLIPSE, OTHER }

    static final String USE = "use";
    static final String ONE_WAY = "oneWay";
    static final String OCCLUDER_LAYERS = "occluderLayers";
    static final String OCCLUDER_MODE = "occluderMode";

    /**
     * One object on a tile, in tile pixels with y down from the tile image's top-left. {@code points} are relative to
     * (x, y) as x, y pairs (polygons and polylines; empty otherwise). {@code id} 0 means "not in the file yet".
     * {@code occluderLayers} is -1 and {@code occluderMode} null when not set.
     */
    record Shape(int id, Kind kind, float x, float y, float width, float height, float rotation, float[] points,
                 Set<Use> uses, boolean oneWay, int occluderLayers, String occluderMode) {

        Shape {
            points = points == null ? new float[0] : points.clone();
            uses = uses.isEmpty() ? EnumSet.noneOf(Use.class) : EnumSet.copyOf(uses);
        }

        static Shape rectangle(float x, float y, float width, float height, Set<Use> uses) {
            return new Shape(0, Kind.RECTANGLE, x, y, width, height, 0f, null, uses, false, -1, null);
        }

        static Shape ellipse(float x, float y, float width, float height, Set<Use> uses) {
            return new Shape(0, Kind.ELLIPSE, x, y, width, height, 0f, null, uses, false, -1, null);
        }

        /** A polygon from absolute tile points: (x, y) is the first point, as Tiled stores it. */
        static Shape polygon(float[] absolute, Set<Use> uses) {
            float[] rel = new float[absolute.length];
            for (int i = 0; i < absolute.length; i += 2) {
                rel[i] = absolute[i] - absolute[0];
                rel[i + 1] = absolute[i + 1] - absolute[1];
            }
            return new Shape(0, Kind.POLYGON, absolute[0], absolute[1], 0f, 0f, 0f, rel, uses, false, -1, null);
        }

        @Override
        public float[] points() {
            return points.clone();
        }

        @Override
        public Set<Use> uses() {
            return uses.isEmpty() ? EnumSet.noneOf(Use.class) : EnumSet.copyOf(uses);
        }

        boolean editable() {
            return kind != Kind.OTHER;
        }

        Shape withId(int newId) {
            return new Shape(newId, kind, x, y, width, height, rotation, points, uses, oneWay, occluderLayers,
                    occluderMode);
        }

        Shape withBounds(float nx, float ny, float nw, float nh) {
            return new Shape(id, kind, nx, ny, nw, nh, rotation, points, uses, oneWay, occluderLayers, occluderMode);
        }

        Shape withPosition(float nx, float ny) {
            return new Shape(id, kind, nx, ny, width, height, rotation, points, uses, oneWay, occluderLayers,
                    occluderMode);
        }

        Shape withPoints(float[] relative) {
            return new Shape(id, kind, x, y, width, height, rotation, relative, uses, oneWay, occluderLayers,
                    occluderMode);
        }

        Shape withUses(Set<Use> newUses) {
            return new Shape(id, kind, x, y, width, height, rotation, points, newUses, oneWay, occluderLayers,
                    occluderMode);
        }

        Shape withOptions(boolean newOneWay, int newLayers, String newMode) {
            return new Shape(id, kind, x, y, width, height, rotation, points, uses, newOneWay, newLayers,
                    newMode == null || newMode.isBlank() ? null : newMode);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Shape s && id == s.id && kind == s.kind && x == s.x && y == s.y && width == s.width
                    && height == s.height && rotation == s.rotation && Arrays.equals(points, s.points)
                    && uses.equals(s.uses) && oneWay == s.oneWay && occluderLayers == s.occluderLayers
                    && Objects.equals(occluderMode, s.occluderMode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, kind, x, y, width, height, Arrays.hashCode(points), uses);
        }

        @Override
        public String toString() {
            return kind + "#" + id + " " + x + "," + y + " " + width + "x" + height + " " + Arrays.toString(points)
                    + " " + uses;
        }
    }

    private TileShapeDocument() {
    }

    // ------------------------------------------------------------------ read

    /** The tile's shapes in file order (empty when it has none). */
    static List<Shape> read(MapDocument doc, Tileset tileset, int localId) {
        Object tile = TilesetProperties.tile(doc, tileset, localId);
        List<Shape> out = new ArrayList<>();
        for (Object o : objects(tile)) {
            out.add(shapeOf(o));
        }
        return out;
    }

    /** Local tile id → its shapes, for every tile of the tileset that has any. */
    static Map<Integer, List<Shape>> all(MapDocument doc, Tileset tileset) {
        Map<Integer, List<Shape>> out = new TreeMap<>();
        Object ts = doc.tilesetNode(tileset);
        if (ts == null) {
            return out;
        }
        for (Object tile : tiles(ts)) {
            List<Object> objects = objects(tile);
            if (objects.isEmpty()) {
                continue;
            }
            List<Shape> shapes = new ArrayList<>();
            for (Object o : objects) {
                shapes.add(shapeOf(o));
            }
            String id = MapDocument.attr(tile, "id");
            if (id != null) {
                out.put((int) Double.parseDouble(id), shapes);
            }
        }
        return out;
    }

    private static List<Object> tiles(Object ts) {
        List<Object> out = new ArrayList<>();
        if (ts instanceof XmlTree.Element e) {
            for (XmlTree.Element c : e.elements()) {
                if (c.name.equals("tile")) {
                    out.add(c);
                }
            }
        } else {
            JsonTree.Node arr = ((JsonTree.Node) ts).get("tiles");
            if (arr != null && arr.items != null) {
                out.addAll(arr.items);
            }
        }
        return out;
    }

    private static Object group(Object tile) {
        if (tile instanceof XmlTree.Element e) {
            return e.child("objectgroup");
        }
        return tile == null ? null : ((JsonTree.Node) tile).get("objectgroup");
    }

    private static List<Object> objects(Object tile) {
        Object group = group(tile);
        List<Object> out = new ArrayList<>();
        if (group instanceof XmlTree.Element g) {
            for (XmlTree.Element o : g.elements()) {
                if (o.name.equals("object")) {
                    out.add(o);
                }
            }
        } else if (group instanceof JsonTree.Node g) {
            JsonTree.Node arr = g.get("objects");
            if (arr != null && arr.items != null) {
                out.addAll(arr.items);
            }
        }
        return out;
    }

    private static Shape shapeOf(Object o) {
        int id = (int) MapDocument.parseFloat(MapDocument.attr(o, "id"), 0f);
        float x = MapDocument.parseFloat(MapDocument.attr(o, "x"), 0f);
        float y = MapDocument.parseFloat(MapDocument.attr(o, "y"), 0f);
        float w = MapDocument.parseFloat(MapDocument.attr(o, "width"), 0f);
        float h = MapDocument.parseFloat(MapDocument.attr(o, "height"), 0f);
        float rotation = MapDocument.parseFloat(MapDocument.attr(o, "rotation"), 0f);
        Kind kind;
        float[] points = null;
        if (o instanceof XmlTree.Element e) {
            XmlTree.Element polygon = e.child("polygon");
            XmlTree.Element polyline = e.child("polyline");
            if (e.attr("gid") != null || e.child("point") != null || e.child("text") != null) {
                kind = Kind.OTHER;
            } else if (polygon != null) {
                kind = Kind.POLYGON;
                points = parsePoints(polygon.attrOr("points", ""));
            } else if (polyline != null) {
                kind = Kind.POLYLINE;
                points = parsePoints(polyline.attrOr("points", ""));
            } else if (e.child("ellipse") != null) {
                kind = Kind.ELLIPSE;
            } else {
                kind = Kind.RECTANGLE;
            }
        } else {
            JsonTree.Node n = (JsonTree.Node) o;
            if (n.get("gid") != null || n.bool("point", false) || n.get("text") != null) {
                kind = Kind.OTHER;
            } else if (n.get("polygon") != null) {
                kind = Kind.POLYGON;
                points = jsonPoints(n.get("polygon"));
            } else if (n.get("polyline") != null) {
                kind = Kind.POLYLINE;
                points = jsonPoints(n.get("polyline"));
            } else if (n.bool("ellipse", false)) {
                kind = Kind.ELLIPSE;
            } else {
                kind = Kind.RECTANGLE;
            }
        }
        String layers = MapDocument.property(o, OCCLUDER_LAYERS);
        int occluderLayers = -1;
        if (layers != null) {
            try {
                occluderLayers = (int) Double.parseDouble(layers.trim());
            } catch (NumberFormatException e) {
                occluderLayers = -1;
            }
        }
        String mode = MapDocument.property(o, OCCLUDER_MODE);
        return new Shape(id, kind, x, y, w, h, rotation, points, usesOf(o),
                "true".equals(MapDocument.property(o, ONE_WAY)), occluderLayers,
                mode == null || mode.isBlank() ? null : mode);
    }

    /** As the runtime reads them: the {@code use} property, else the type/class, else collision. */
    static Set<Use> usesOf(Object o) {
        Set<Use> out = EnumSet.noneOf(Use.class);
        String use = MapDocument.property(o, USE);
        if (use != null) {
            for (String token : use.split(",")) {
                Use u = Use.parse(token);
                if (u != null) {
                    out.add(u);
                }
            }
            return out;
        }
        String type = classOf(o);
        if (type == null || type.isBlank()) {
            out.add(Use.COLLISION);
            return out;
        }
        Use u = Use.parse(type);
        if (u != null) {
            out.add(u);
        }
        return out;
    }

    private static String classOf(Object o) {
        String type = MapDocument.attr(o, "type");
        return type != null ? type : MapDocument.attr(o, "class");
    }

    static float[] parsePoints(String text) {
        List<Float> values = new ArrayList<>();
        for (String pair : text.trim().split("\\s+")) {
            if (pair.isEmpty()) {
                continue;
            }
            String[] xy = pair.split(",");
            if (xy.length == 2) {
                values.add(MapDocument.parseFloat(xy[0], 0f));
                values.add(MapDocument.parseFloat(xy[1], 0f));
            }
        }
        float[] out = new float[values.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = values.get(i);
        }
        return out;
    }

    private static float[] jsonPoints(JsonTree.Node arr) {
        if (arr.items == null) {
            return new float[0];
        }
        float[] out = new float[arr.items.size() * 2];
        for (int i = 0; i < arr.items.size(); i++) {
            out[i * 2] = (float) arr.items.get(i).number("x", 0);
            out[i * 2 + 1] = (float) arr.items.get(i).number("y", 0);
        }
        return out;
    }

    /** Tiled's number format: no ".0" on whole numbers. */
    static String number(float v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e9f) {
            return Long.toString((long) v);
        }
        return new BigDecimal(Float.toString(v)).stripTrailingZeros().toPlainString();
    }

    static String points(float[] points) {
        StringJoiner sj = new StringJoiner(" ");
        for (int i = 0; i + 1 < points.length; i += 2) {
            sj.add(number(points[i]) + "," + number(points[i + 1]));
        }
        return sj.toString();
    }

    // ------------------------------------------------------------------ checks

    /** Why a shape cannot be saved, or null: polygons need 3 points, polylines 2, the rest a size. */
    static String problem(Shape s) {
        return switch (s.kind()) {
            case POLYGON -> s.points.length < 6 ? "A polygon needs at least 3 points" : null;
            case POLYLINE -> s.points.length < 4 ? "A polyline needs at least 2 points" : null;
            case RECTANGLE, ELLIPSE -> s.width() > 0f && s.height() > 0f ? null
                    : "A " + s.kind().name().toLowerCase(Locale.ROOT) + " needs a width and a height";
            case OTHER -> null;
        };
    }

    // ------------------------------------------------------------------ write

    /**
     * Replaces the tile's shapes with {@code shapes} and returns the undoable change (already applied). Objects are
     * matched by id: unchanged ones are left as read, changed ones are updated in place (their other attributes and
     * properties kept), missing ones are removed and new ones (id 0) are added with the next free id. An emptied
     * object group is removed, and so is a tile left with nothing.
     *
     * @throws IllegalArgumentException when a shape cannot be saved ({@link #problem})
     */
    static MapDocument.Change write(MapDocument doc, Tileset tileset, int localId, List<Shape> shapes, String label) {
        for (Shape s : shapes) {
            String p = problem(s);
            if (p != null) {
                throw new IllegalArgumentException(p);
            }
        }
        List<Shape> copy = List.copyOf(shapes);
        Runnable edit = () -> apply(doc, tileset, localId, copy);
        return tileset.file() != null ? doc.editTileset(label, tileset.file(), edit) : doc.edit(label, edit);
    }

    private static void apply(MapDocument doc, Tileset tileset, int localId, List<Shape> shapes) {
        Object ts = doc.tilesetNode(tileset);
        int tsDepth = tileset.file() != null ? 0 : 1;
        int tileDepth = tsDepth + 1;
        int groupDepth = tileDepth + 1;
        Object tile = TilesetProperties.tile(doc, tileset, localId);
        if (tile == null && shapes.isEmpty()) {
            return;
        }
        if (tile == null) {
            tile = TilesetProperties.addTile(ts, localId, tsDepth);
        }
        Object group = group(tile);
        if (group == null && !shapes.isEmpty()) {
            group = addGroup(tile, tileDepth);
        }
        Map<Integer, Object> byId = new LinkedHashMap<>();
        int nextId = 1;
        for (Object o : objects(tile)) {
            int id = (int) MapDocument.parseFloat(MapDocument.attr(o, "id"), 0f);
            byId.put(id, o);
            nextId = Math.max(nextId, id + 1);
        }
        Set<Integer> kept = new java.util.HashSet<>();
        for (Shape s : shapes) {
            if (s.id() > 0 && byId.containsKey(s.id())) {
                kept.add(s.id());
            }
        }
        for (Map.Entry<Integer, Object> e : byId.entrySet()) {
            if (!kept.contains(e.getKey())) {
                removeObject(group, e.getValue());
            }
        }
        for (Shape s : shapes) {
            Object existing = s.id() > 0 ? byId.get(s.id()) : null;
            if (existing != null) {
                Shape old = shapeOf(existing);
                if (!old.equals(s)) {
                    update(existing, old, s, groupDepth + 1);
                }
            } else {
                Shape fresh = s.withId(nextId++);
                addObject(group, fresh, groupDepth);
            }
        }
        if (group != null && objects(tile).isEmpty()) {
            removeGroup(tile, group);
        }
        if (TilesetProperties.empty(tile)) {
            TilesetProperties.removeTile(ts, tile);
        }
    }

    private static Object addGroup(Object tile, int tileDepth) {
        if (tile instanceof XmlTree.Element t) {
            XmlTree.Element g = new XmlTree.Element("objectgroup");
            g.created = true;
            g.attr("draworder", "index");
            // Tiled writes a tile's children as properties, image, objectgroup, animation
            int at = 0;
            List<XmlTree.Element> elements = t.elements();
            for (int i = 0; i < elements.size(); i++) {
                String n = elements.get(i).name;
                if (n.equals("properties") || n.equals("image")) {
                    at = i + 1;
                }
            }
            t.insert(at, g, tileDepth);
            return g;
        }
        JsonTree.Node g = JsonTree.Node.object();
        g.put("draworder", JsonTree.Node.string("index"));
        g.put("name", JsonTree.Node.string(""));
        g.put("objects", JsonTree.Node.array());
        g.put("opacity", JsonTree.Node.number(1));
        g.put("type", JsonTree.Node.string("objectgroup"));
        g.put("visible", JsonTree.Node.bool(true));
        g.put("x", JsonTree.Node.number(0));
        g.put("y", JsonTree.Node.number(0));
        ((JsonTree.Node) tile).put("objectgroup", g);
        return g;
    }

    private static void removeGroup(Object tile, Object group) {
        if (tile instanceof XmlTree.Element t) {
            t.remove((XmlTree.Element) group);
        } else {
            ((JsonTree.Node) tile).put("objectgroup", null);
        }
    }

    private static void removeObject(Object group, Object object) {
        if (group instanceof XmlTree.Element g) {
            g.remove((XmlTree.Element) object);
        } else {
            ((JsonTree.Node) group).get("objects").items.removeIf(x -> x == object);
        }
    }

    private static void addObject(Object group, Shape s, int groupDepth) {
        if (group instanceof XmlTree.Element g) {
            XmlTree.Element o = new XmlTree.Element("object");
            o.created = true;
            o.attr("id", Integer.toString(s.id()));
            Shape blank = new Shape(s.id(), s.kind(), Float.NaN, Float.NaN, 0f, 0f, 0f, null, Set.of(), false, -1,
                    null);
            update(o, blank, s, groupDepth + 1);
            g.insert(Integer.MAX_VALUE, o, groupDepth);
            return;
        }
        JsonTree.Node o = JsonTree.Node.object();
        o.put("id", JsonTree.Node.number(s.id()));
        Shape blank = new Shape(s.id(), s.kind(), Float.NaN, Float.NaN, 0f, 0f, 0f, null, Set.of(), false, -1, null);
        update(o, blank, s, groupDepth + 1);
        if (o.get("name") == null) {
            o.put("name", JsonTree.Node.string(""));
        }
        if (o.get("rotation") == null) {
            o.put("rotation", JsonTree.Node.number(0));
        }
        if (o.get("visible") == null) {
            o.put("visible", JsonTree.Node.bool(true));
        }
        if (o.get("width") == null) {
            o.put("width", JsonTree.Node.number(0));
            o.put("height", JsonTree.Node.number(0));
        }
        // Tiled writes an object's keys in alphabetical order
        Map<String, JsonTree.Node> sorted = new TreeMap<>(o.fields);
        o.fields.clear();
        o.fields.putAll(sorted);
        ((JsonTree.Node) group).get("objects").items.add(o);
    }

    /** Writes the fields of {@code s} that differ from {@code old} into the object node. */
    private static void update(Object o, Shape old, Shape s, int depth) {
        boolean xml = o instanceof XmlTree.Element;
        if (!s.uses().equals(old.uses())) {
            writeUses(o, s.uses(), depth);
        }
        if (s.x() != old.x()) {
            MapDocument.setAttr(o, "x", number(s.x()), "number");
        }
        if (s.y() != old.y()) {
            MapDocument.setAttr(o, "y", number(s.y()), "number");
        }
        boolean sized = s.kind() == Kind.RECTANGLE || s.kind() == Kind.ELLIPSE;
        if (s.width() != old.width() || s.height() != old.height() || Float.isNaN(old.x())) {
            if (sized || !xml) {
                MapDocument.setAttr(o, "width", number(s.width()), "number");
                MapDocument.setAttr(o, "height", number(s.height()), "number");
            } else {
                MapDocument.setAttr(o, "width", null, "number");
                MapDocument.setAttr(o, "height", null, "number");
            }
        }
        if (s.rotation() != old.rotation()) {
            if (xml) {
                MapDocument.setAttr(o, "rotation", s.rotation() == 0f ? null : number(s.rotation()), "number");
            } else {
                MapDocument.setAttr(o, "rotation", number(s.rotation()), "number");
            }
        }
        if (s.oneWay() != old.oneWay()) {
            MapDocument.setProperty(o, ONE_WAY, "bool", s.oneWay() ? "true" : null, depth);
        }
        if (s.occluderLayers() != old.occluderLayers()) {
            MapDocument.setProperty(o, OCCLUDER_LAYERS, "int",
                    s.occluderLayers() < 0 ? null : Integer.toString(s.occluderLayers()), depth);
        }
        if (!Objects.equals(s.occluderMode(), old.occluderMode())) {
            MapDocument.setProperty(o, OCCLUDER_MODE, "string", s.occluderMode(), depth);
        }
        if (s.kind() != old.kind() || !Arrays.equals(s.points, old.points) || Float.isNaN(old.x())) {
            writeGeometry(o, s, depth);
        }
    }

    /** The class (or type) names the first use; a {@code use} property lists them when one name is not enough. */
    private static void writeUses(Object o, Set<Use> uses, int depth) {
        String key = MapDocument.attr(o, "type") == null && MapDocument.attr(o, "class") != null ? "class" : "type";
        Use first = uses.isEmpty() ? Use.COLLISION : uses.iterator().next();
        boolean hadUse = MapDocument.property(o, USE) != null;
        if (o instanceof XmlTree.Element e && e.attr(key) == null) {
            // a new attribute: Tiled writes id, name, type, x, y, ...
            LinkedHashMap<String, String> attrs = new LinkedHashMap<>(e.attrs);
            e.attrs.clear();
            for (Map.Entry<String, String> a : attrs.entrySet()) {
                if (a.getKey().equals("x") || a.getKey().equals("y") || a.getKey().equals("width")
                        || a.getKey().equals("height") || a.getKey().equals("rotation") || a.getKey().equals("gid")
                        || a.getKey().equals("visible")) {
                    if (e.attr(key) == null) {
                        e.attr(key, first.id());
                    }
                }
                e.attr(a.getKey(), a.getValue());
            }
            if (e.attr(key) == null) {
                e.attr(key, first.id());
            }
        } else {
            MapDocument.setAttr(o, key, first.id(), "string");
        }
        if (uses.size() > 1 || key.equals("class") || hadUse) {
            StringJoiner sj = new StringJoiner(",");
            for (Use u : uses) {
                sj.add(u.id());
            }
            MapDocument.setProperty(o, USE, "string", sj.toString(), depth);
        } else {
            MapDocument.setProperty(o, USE, "string", null, depth);
        }
    }

    private static void writeGeometry(Object o, Shape s, int depth) {
        if (o instanceof XmlTree.Element e) {
            for (String n : List.of("polygon", "polyline", "ellipse")) {
                XmlTree.Element c = e.child(n);
                boolean wanted = switch (n) {
                    case "polygon" -> s.kind() == Kind.POLYGON;
                    case "polyline" -> s.kind() == Kind.POLYLINE;
                    default -> s.kind() == Kind.ELLIPSE;
                };
                if (c != null && !wanted) {
                    e.remove(c);
                } else if (c == null && wanted) {
                    c = new XmlTree.Element(n);
                    c.created = true;
                    e.insert(Integer.MAX_VALUE, c, depth);
                }
                if (wanted && !n.equals("ellipse")) {
                    c.attr("points", points(s.points));
                }
            }
            return;
        }
        JsonTree.Node n = (JsonTree.Node) o;
        n.put("polygon", null);
        n.put("polyline", null);
        n.put("ellipse", null);
        switch (s.kind()) {
            case POLYGON, POLYLINE -> {
                JsonTree.Node arr = JsonTree.Node.array();
                for (int i = 0; i + 1 < s.points.length; i += 2) {
                    JsonTree.Node p = JsonTree.Node.object();
                    p.put("x", JsonTree.Node.number(number(s.points[i])));
                    p.put("y", JsonTree.Node.number(number(s.points[i + 1])));
                    arr.items.add(p);
                }
                n.put(s.kind() == Kind.POLYGON ? "polygon" : "polyline", arr);
            }
            case ELLIPSE -> n.put("ellipse", JsonTree.Node.bool(true));
            default -> {
            }
        }
    }
}
