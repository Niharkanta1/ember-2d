package dev.ember2d.editor.map;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import dev.ember2d.editor.map.MapDocument.LayerKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Object edits on a {@link MapDocument} (F-074): reading the objects of object layers, and adding, moving, resizing,
 * deleting, duplicating and pasting points and rectangles, their name, type and custom properties, and an object
 * layer's {@code spawn} toggle. Each edit applies at once and returns one undoable change. Objects keep their ids
 * ({@code nextobjectid} moves on for new ones) and every attribute and property the editor does not handle; other
 * shapes are refused, never rewritten.
 */
final class ObjectLayerOps {

    /** What an add, duplicate or paste did: the change and the new objects' ids. */
    record Added(MapDocument.Change change, List<Integer> ids) {
    }

    /** Tiled's attribute order on {@code <object>} (TMX). */
    private static final List<String> TMX_ORDER = List.of("id", "name", "type", "class", "x", "y", "width", "height",
            "rotation", "gid", "visible");
    /** Children that make a TMX object something other than a rectangle or point. */
    private static final Set<String> OTHER_CHILDREN = Set.of("ellipse", "polygon", "polyline", "text");

    private final MapDocument doc;

    ObjectLayerOps(MapDocument doc) {
        this.doc = Objects.requireNonNull(doc, "doc");
    }

    // ------------------------------------------------------------------ reading

    /** The object layers, by path, in file order. */
    List<String> objectLayers() {
        List<String> out = new ArrayList<>();
        for (Object l : doc.allLayers(doc.root())) {
            if (doc.kind(l) == LayerKind.OBJECTS) {
                out.add(doc.pathOf(l));
            }
        }
        return out;
    }

    /** The objects of an object layer, in file order (Tiled draws later ones on top). */
    List<MapObjectData> objects(String layerPath) {
        List<MapObjectData> out = new ArrayList<>();
        for (Object o : nodes(requireLayer(layerPath))) {
            out.add(read(o));
        }
        return out;
    }

    /** An object by id, or null. */
    MapObjectData object(int id) {
        Object node = find(id);
        return node == null ? null : read(node);
    }

    /** The path of the layer holding an object, or null. */
    String layerOf(int id) {
        for (String path : objectLayers()) {
            for (Object o : nodes(doc.layer(path))) {
                if (idOf(o) == id) {
                    return path;
                }
            }
        }
        return null;
    }

    /** Whether an object layer is left out of spawning ({@code spawn = false}). */
    boolean spawnOff(String layerPath) {
        return "false".equalsIgnoreCase(MapDocument.property(requireLayer(layerPath), "spawn"));
    }

    static MapObjectData read(Object node) {
        int id = idOf(node);
        String name = MapDocument.attr(node, "name");
        String type = MapDocument.attr(node, "type");
        if (type == null || type.isEmpty()) {
            String cls = MapDocument.attr(node, "class");
            type = cls != null ? cls : type;
        }
        float x = MapDocument.parseFloat(MapDocument.attr(node, "x"), 0f);
        float y = MapDocument.parseFloat(MapDocument.attr(node, "y"), 0f);
        float w = MapDocument.parseFloat(MapDocument.attr(node, "width"), 0f);
        float h = MapDocument.parseFloat(MapDocument.attr(node, "height"), 0f);
        float rotation = MapDocument.parseFloat(MapDocument.attr(node, "rotation"), 0f);
        Map<String, MapObjectData.TypedValue> props = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : MapDocument.properties(node).entrySet()) {
            String t = MapDocument.propertyType(node, e.getKey());
            if ("class".equals(t)) {
                props.put(e.getKey(), new MapObjectData.TypedValue("class", "")); // members are kept, not shown here
            } else {
                props.put(e.getKey(), new MapObjectData.TypedValue(t == null ? "string" : t, e.getValue()));
            }
        }
        return new MapObjectData(id, name, type, x, y, w, h, rotation, shapeOf(node), props);
    }

    private static MapObjectData.Shape shapeOf(Object node) {
        if (MapDocument.attr(node, "gid") != null || MapDocument.attr(node, "template") != null) {
            return MapObjectData.Shape.OTHER;
        }
        if (node instanceof XmlTree.Element e) {
            for (XmlTree.Element c : e.elements()) {
                if (OTHER_CHILDREN.contains(c.name)) {
                    return MapObjectData.Shape.OTHER;
                }
                if (c.name.equals("point")) {
                    return MapObjectData.Shape.POINT;
                }
            }
            return MapObjectData.Shape.RECTANGLE;
        }
        JsonTree.Node n = (JsonTree.Node) node;
        for (String k : List.of("ellipse", "polygon", "polyline", "text")) {
            JsonTree.Node v = n.get(k);
            if (v != null && !(v.type == JsonTree.Type.BOOLEAN && "false".equals(v.text))) {
                return MapObjectData.Shape.OTHER;
            }
        }
        return n.bool("point", false) ? MapObjectData.Shape.POINT : MapObjectData.Shape.RECTANGLE;
    }

    // ------------------------------------------------------------------ edits

    /**
     * Adds a point (width and height ignored) or a rectangle to an object layer, on top.
     *
     * @param type the object's type (a prefab id), or empty
     */
    Added add(String layerPath, String name, String type, float x, float y, float width, float height,
            boolean point) {
        return add(layerPath, name, type, x, y, width, height, point, Map.of(), point ? "Add point" : "Add rectangle");
    }

    /** As {@link #add}, with custom properties (plain types), in one undo step named {@code label}. */
    Added add(String layerPath, String name, String type, float x, float y, float width, float height,
            boolean point, Map<String, MapObjectData.TypedValue> properties, String label) {
        Object layer = requireLayer(layerPath);
        Map<String, String> checked = new LinkedHashMap<>();
        for (Map.Entry<String, MapObjectData.TypedValue> p : properties.entrySet()) {
            checked.put(p.getKey(), check(p.getValue().type(), p.getValue().value()));
        }
        int[] id = new int[1];
        MapDocument.Change c = doc.edit(label, () -> {
            id[0] = takeObjectId();
            Object n = create(id[0], name, type, x, y, point ? 0f : width, point ? 0f : height, point);
            attach(layer, n);
            for (Map.Entry<String, MapObjectData.TypedValue> p : properties.entrySet()) {
                MapDocument.setProperty(n, p.getKey(), p.getValue().type(), checked.get(p.getKey()),
                        depthOf(layer) + 1);
            }
        });
        return new Added(c, List.of(id[0]));
    }

    /** Moves objects by a pixel offset. */
    MapDocument.Change move(Collection<Integer> ids, float dx, float dy) {
        List<Object> nodes = editable(ids, "move");
        return doc.edit(nodes.size() == 1 ? "Move object" : "Move " + nodes.size() + " objects", () -> {
            for (Object n : nodes) {
                float x = MapDocument.parseFloat(MapDocument.attr(n, "x"), 0f);
                float y = MapDocument.parseFloat(MapDocument.attr(n, "y"), 0f);
                setNumber(n, "x", x + dx);
                setNumber(n, "y", y + dy);
            }
        });
    }

    /** Sets a rectangle's bounds (pixels; width and height at least 0); a point only takes the position. */
    MapDocument.Change setBounds(int id, float x, float y, float width, float height) {
        Object n = editable(List.of(id), "resize").get(0);
        boolean point = shapeOf(n) == MapObjectData.Shape.POINT;
        return doc.edit(point ? "Move object" : "Resize object", () -> {
            setNumber(n, "x", x);
            setNumber(n, "y", y);
            if (!point) {
                setNumber(n, "width", Math.max(0f, width));
                setNumber(n, "height", Math.max(0f, height));
            }
        });
    }

    /** Deletes objects of any shape. */
    MapDocument.Change delete(Collection<Integer> ids) {
        List<Object> nodes = nodesOf(ids);
        return doc.edit(nodes.size() == 1 ? "Delete object" : "Delete " + nodes.size() + " objects", () -> {
            for (Object n : nodes) {
                detach(n);
            }
        });
    }

    /** Copies objects (points and rectangles) next to themselves, offset by (dx, dy) pixels, with new ids. */
    Added duplicate(Collection<Integer> ids, float dx, float dy) {
        List<Object> nodes = editable(ids, "duplicate");
        List<Integer> made = new ArrayList<>();
        MapDocument.Change c = doc.edit(nodes.size() == 1 ? "Duplicate object" : "Duplicate " + nodes.size()
                + " objects", () -> {
                    for (Object n : nodes) {
                        Object layer = layerNodeOf(n);
                        Object copy = MapDocument.copy(n);
                        int id = takeObjectId();
                        setInt(copy, "id", id);
                        setNumber(copy, "x", MapDocument.parseFloat(MapDocument.attr(n, "x"), 0f) + dx);
                        setNumber(copy, "y", MapDocument.parseFloat(MapDocument.attr(n, "y"), 0f) + dy);
                        attach(layer, copy);
                        made.add(id);
                    }
                });
        return new Added(c, List.copyOf(made));
    }

    /**
     * Pastes copied objects (from this map or another, TMX or TMJ) into a layer, offset by (dx, dy) pixels, with new
     * ids. Name, type, bounds, rotation and plain custom properties are pasted.
     */
    Added paste(String layerPath, List<MapObjectData> clips, float dx, float dy) {
        Object layer = requireLayer(layerPath);
        for (MapObjectData o : clips) {
            if (!o.editable()) {
                throw new IllegalArgumentException("Only points and rectangles can be pasted");
            }
        }
        List<Integer> made = new ArrayList<>();
        MapDocument.Change c = doc.edit(clips.size() == 1 ? "Paste object" : "Paste " + clips.size() + " objects",
                () -> {
                    for (MapObjectData o : clips) {
                        int id = takeObjectId();
                        Object n = create(id, o.name(), o.type(), o.x() + dx, o.y() + dy, o.width(), o.height(),
                                o.point());
                        if (o.rotation() != 0f) {
                            setNumber(n, "rotation", o.rotation());
                        }
                        attach(layer, n);
                        int depth = depthOf(layer) + 1;
                        for (Map.Entry<String, MapObjectData.TypedValue> p : o.properties().entrySet()) {
                            if (!p.getValue().type().equals("class")) {
                                MapDocument.setProperty(n, p.getKey(), p.getValue().type(), p.getValue().value(),
                                        depth);
                            }
                        }
                        made.add(id);
                    }
                });
        return new Added(c, List.copyOf(made));
    }

    MapDocument.Change setName(int id, String name) {
        Object n = require(id);
        String value = name == null || name.isEmpty() ? (doc.json() ? "" : null) : name;   // TMJ always has a name
        return doc.edit("Rename object", () -> setAttr(n, "name", value, "string"));
    }

    /** Sets the object's type (its prefab); written where the file keeps it ({@code type}, or {@code class}). */
    MapDocument.Change setType(int id, String type) {
        Object n = require(id);
        String value = type == null || type.isEmpty() ? (doc.json() ? "" : null) : type;
        return doc.edit("Object type", () -> {
            if (MapDocument.attr(n, "class") != null && MapDocument.attr(n, "type") == null) {
                setAttr(n, "class", value, "string");
            } else {
                setAttr(n, "type", value, "string");
            }
        });
    }

    /**
     * Sets a custom property (Tiled type "string", "int", "float", "bool", "color", "file" or "object") or removes
     * it (value null). Class-typed properties are kept as they are and cannot be set here.
     */
    MapDocument.Change setProperty(int id, String name, String type, String value) {
        Object n = require(id);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A property needs a name");
        }
        if ("class".equals(MapDocument.propertyType(n, name)) || "class".equals(type)) {
            throw new IllegalArgumentException("Class properties are edited in Tiled");
        }
        String checked = value == null ? null : check(type, value);
        int depth = depthOf(layerNodeOf(n)) + 1;
        return doc.edit((value == null ? "Remove property " : "Property ") + name,
                () -> MapDocument.setProperty(n, name, type, checked, depth));
    }

    /** Turns spawning of an object layer's objects on (no property) or off ({@code spawn = false}). */
    MapDocument.Change setSpawnOff(String layerPath, boolean off) {
        Object layer = requireLayer(layerPath);
        int depth = depthOf(layer);
        return doc.edit(off ? "Layer not spawned" : "Layer spawned",
                () -> MapDocument.setProperty(layer, "spawn", "bool", off ? "false" : null, depth));
    }

    /** A value in the form Tiled writes for the type; throws for values the type cannot hold. */
    static String check(String type, String value) {
        String v = value.trim();
        try {
            return switch (type) {
                case "int", "object" -> Integer.toString(Integer.parseInt(v));
                case "float" -> number(Float.parseFloat(v));
                case "bool" -> {
                    if (!v.equals("true") && !v.equals("false")) {
                        throw new IllegalArgumentException("A bool is true or false (was " + value + ")");
                    }
                    yield v;
                }
                case "color" -> {
                    if (!v.matches("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
                        throw new IllegalArgumentException("A color is #RRGGBB or #AARRGGBB (was " + value + ")");
                    }
                    yield v.toLowerCase(Locale.ROOT);
                }
                case "string", "file" -> value;
                default -> throw new IllegalArgumentException("Unknown property type " + type);
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a " + type + ": " + value);
        }
    }

    // ------------------------------------------------------------------ tree helpers

    private Object requireLayer(String path) {
        Object l = doc.layer(path);
        if (l == null || doc.kind(l) != LayerKind.OBJECTS) {
            throw new IllegalArgumentException("No object layer " + path);
        }
        return l;
    }

    private Object require(int id) {
        Object n = find(id);
        if (n == null) {
            throw new IllegalArgumentException("No object " + id);
        }
        return n;
    }

    private List<Object> nodesOf(Collection<Integer> ids) {
        List<Object> out = new ArrayList<>();
        for (int id : new LinkedHashSet<>(ids)) {
            out.add(require(id));
        }
        return out;
    }

    private List<Object> editable(Collection<Integer> ids, String what) {
        List<Object> nodes = nodesOf(ids);
        for (Object n : nodes) {
            if (shapeOf(n) == MapObjectData.Shape.OTHER) {
                throw new IllegalArgumentException("Object " + idOf(n) + " is not a point or rectangle; " + what
                        + " it in Tiled");
            }
        }
        return nodes;
    }

    private Object find(int id) {
        for (String path : objectLayers()) {
            for (Object o : nodes(doc.layer(path))) {
                if (idOf(o) == id) {
                    return o;
                }
            }
        }
        return null;
    }

    private Object layerNodeOf(Object object) {
        for (String path : objectLayers()) {
            Object l = doc.layer(path);
            for (Object o : nodes(l)) {
                if (o == object) {
                    return l;
                }
            }
        }
        throw new IllegalStateException("object not in a layer");
    }

    private static List<Object> nodes(Object layer) {
        List<Object> out = new ArrayList<>();
        if (layer instanceof XmlTree.Element e) {
            for (XmlTree.Element c : e.elements()) {
                if (c.name.equals("object")) {
                    out.add(c);
                }
            }
        } else {
            JsonTree.Node arr = ((JsonTree.Node) layer).get("objects");
            if (arr != null && arr.items != null) {
                out.addAll(arr.items);
            }
        }
        return out;
    }

    private static int idOf(Object node) {
        String id = MapDocument.attr(node, "id");
        try {
            return id == null ? 0 : (int) Double.parseDouble(id);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The file depth of a layer element (the map's children are at 1). */
    private int depthOf(Object layer) {
        return doc.depthOf(layer) + 1;
    }

    private void attach(Object layer, Object object) {
        if (layer instanceof XmlTree.Element e) {
            e.insert(Integer.MAX_VALUE, (XmlTree.Element) object, depthOf(layer));
        } else {
            JsonTree.Node l = (JsonTree.Node) layer;
            JsonTree.Node arr = l.get("objects");
            if (arr == null) {
                arr = JsonTree.Node.array();
                l.put("objects", arr);
            }
            arr.items.add((JsonTree.Node) object);
        }
    }

    private void detach(Object object) {
        Object layer = layerNodeOf(object);
        if (layer instanceof XmlTree.Element e) {
            e.remove((XmlTree.Element) object);
        } else {
            ((JsonTree.Node) layer).get("objects").items.removeIf(n -> n == object);
        }
    }

    private Object create(int id, String name, String type, float x, float y, float w, float h, boolean point) {
        if (!doc.json()) {
            XmlTree.Element e = new XmlTree.Element("object");
            e.created = true;
            e.attr("id", Integer.toString(id));
            if (name != null && !name.isEmpty()) {
                e.attr("name", name);
            }
            if (type != null && !type.isEmpty()) {
                e.attr("type", type);
            }
            e.attr("x", number(x));
            e.attr("y", number(y));
            if (!point) {
                e.attr("width", number(w));
                e.attr("height", number(h));
            } else {
                XmlTree.Element p = new XmlTree.Element("point");
                p.created = true;
                e.children.add(p);
            }
            return e;
        }
        // Tiled writes object keys in alphabetical order
        JsonTree.Node n = JsonTree.Node.object();
        n.put("height", JsonTree.Node.number(number(point ? 0f : h)));
        n.put("id", JsonTree.Node.number(id));
        n.put("name", JsonTree.Node.string(name == null ? "" : name));
        if (point) {
            n.put("point", JsonTree.Node.bool(true));
        }
        n.put("rotation", JsonTree.Node.number(0));
        n.put("type", JsonTree.Node.string(type == null ? "" : type));
        n.put("visible", JsonTree.Node.bool(true));
        n.put("width", JsonTree.Node.number(number(point ? 0f : w)));
        n.put("x", JsonTree.Node.number(number(x)));
        n.put("y", JsonTree.Node.number(number(y)));
        return n;
    }

    /** The next free object id; {@code nextobjectid} moves on. */
    private int takeObjectId() {
        int next = (int) MapDocument.parseFloat(MapDocument.attr(doc.root(), "nextobjectid"), 0f);
        int used = 0;
        for (String path : objectLayers()) {
            for (Object o : nodes(doc.layer(path))) {
                used = Math.max(used, idOf(o));
            }
        }
        next = Math.max(next, used + 1);
        MapDocument.setAttr(doc.root(), "nextobjectid", Integer.toString(next + 1), "number");
        return next;
    }

    private static void setNumber(Object node, String key, float value) {
        setAttr(node, key, number(value), "number");
    }

    private static void setInt(Object node, String key, int value) {
        setAttr(node, key, Integer.toString(value), "number");
    }

    /** Sets an attribute in Tiled's order (TMX) or a key (TMJ); null removes it. */
    private static void setAttr(Object node, String key, String value, String type) {
        if (node instanceof XmlTree.Element e && value != null && !e.attrs.containsKey(key)) {
            int at = TMX_ORDER.indexOf(key);
            LinkedHashMap<String, String> copy = new LinkedHashMap<>(e.attrs);
            e.attrs.clear();
            boolean placed = false;
            for (Map.Entry<String, String> a : copy.entrySet()) {
                int ai = TMX_ORDER.indexOf(a.getKey());
                if (!placed && at >= 0 && ai > at) {
                    e.attrs.put(key, value);
                    placed = true;
                }
                e.attrs.put(a.getKey(), a.getValue());
            }
            if (!placed) {
                e.attrs.put(key, value);
            }
            return;
        }
        MapDocument.setAttr(node, key, value, type);
    }

    /** A pixel number as Tiled writes it: no trailing ".0", at most 4 decimals. */
    static String number(float value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9) {
            return Long.toString((long) value);
        }
        String s = String.format(Locale.ROOT, "%.4f", value);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }
}
