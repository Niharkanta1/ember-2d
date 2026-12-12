package dev.ember2d.editor.map;

import dev.ember2d.editor.map.MapDocument.LayerKind;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Layer edits on a {@link MapDocument} (F-056): draw order, render layer, parallax and the other layer attributes,
 * and adding, removing, renaming and duplicating layers. Each method applies the edit and returns it as one undoable
 * change. Attributes are written as Tiled writes them: in Tiled's attribute order, and removed when they equal
 * Tiled's default (parallax 1, offset 0, opacity 1, no tint).
 */
final class LayerOps {

    /** Tiled's attribute order on layer elements (TMX), used to place an attribute the file did not have. */
    private static final List<String> TMX_ORDER = List.of("id", "name", "class", "x", "y", "width", "height",
            "visible", "locked", "opacity", "tintcolor", "offsetx", "offsety", "parallaxx", "parallaxy", "repeatx",
            "repeaty");

    private final MapDocument doc;

    LayerOps(MapDocument doc) {
        this.doc = Objects.requireNonNull(doc, "doc");
    }

    private Object require(String path) {
        Object layer = doc.layer(path);
        if (layer == null) {
            throw new IllegalArgumentException("No layer " + path);
        }
        return layer;
    }

    private Object parent(String parentPath) {
        if (parentPath == null || parentPath.isEmpty()) {
            return doc.root();
        }
        Object p = require(parentPath);
        if (doc.kind(p) != LayerKind.GROUP) {
            throw new IllegalArgumentException(parentPath + " is not a group");
        }
        return p;
    }

    /** File nesting depth of a layer container: the map's children sit at depth 1 under the map (0). */
    private int fileDepth(Object container) {
        return container == doc.root() ? 0 : doc.depthOf(container) + 1;
    }

    /**
     * Moves a layer to position {@code index} among the layers of {@code newParentPath} (empty = the map); the
     * layer keeps its id. A group cannot move into itself.
     */
    MapDocument.Change move(String layerPath, String newParentPath, int index) {
        Object layer = require(layerPath);
        Object target = parent(newParentPath);
        for (Object p = target; p != null && p != doc.root(); p = doc.parentOf(p)) {
            if (p == layer) {
                throw new IllegalArgumentException("A group cannot move into itself");
            }
        }
        return doc.edit("Move layer " + doc.name(layer), () -> {
            Object from = doc.parentOf(layer);
            detach(from, layer);
            attach(target, layer, index);
        });
    }

    private void detach(Object parent, Object layer) {
        if (parent instanceof XmlTree.Element e) {
            e.remove((XmlTree.Element) layer);
        } else {
            JsonTree.Node arr = ((JsonTree.Node) parent).get("layers");
            arr.items.removeIf(n -> n == layer);
        }
    }

    private void attach(Object parent, Object layer, int index) {
        List<Object> siblings = doc.childLayers(parent);
        int i = Math.max(0, Math.min(index, siblings.size()));
        if (parent instanceof XmlTree.Element e) {
            int elementIndex;
            List<XmlTree.Element> elements = e.elements();
            if (i < siblings.size()) {
                elementIndex = indexOf(elements, siblings.get(i));
            } else if (!siblings.isEmpty()) {
                elementIndex = indexOf(elements, siblings.get(siblings.size() - 1)) + 1;
            } else {
                elementIndex = elements.size();
            }
            e.insert(elementIndex, (XmlTree.Element) layer, fileDepth(parent));
        } else {
            JsonTree.Node p = (JsonTree.Node) parent;
            JsonTree.Node arr = p.get("layers");
            if (arr == null) {
                arr = JsonTree.Node.array();
                p.put("layers", arr);
            }
            arr.items.add(i, (JsonTree.Node) layer);
        }
    }

    private static int indexOf(List<XmlTree.Element> list, Object item) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == item) {
                return i;
            }
        }
        return list.size();
    }

    /**
     * Sets the layer's {@code renderLayer} property. Null, blank or the inherited value (the group's, or
     * {@code world}) removes it.
     */
    MapDocument.Change setRenderLayer(String layerPath, String renderLayer) {
        Object layer = require(layerPath);
        String inherited = inheritedRenderLayer(layer);
        String value = renderLayer == null || renderLayer.isBlank() || renderLayer.trim().equals(inherited) ? null
                : renderLayer.trim();
        return doc.edit("Render layer of " + doc.name(layer),
                () -> MapDocument.setProperty(layer, MapDocument.RENDER_LAYER, "string", value,
                        fileDepth(doc.parentOf(layer)) + 1));
    }

    /** The render layer a layer gets from its groups (or {@code world}) when it sets none itself. */
    String inheritedRenderLayer(Object layer) {
        for (Object p = doc.parentOf(layer); p != null && p != doc.root(); p = doc.parentOf(p)) {
            String v = MapDocument.property(p, MapDocument.RENDER_LAYER);
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return MapDocument.DEFAULT_RENDER_LAYER;
    }

    MapDocument.Change setParallax(String layerPath, float x, float y) {
        Object layer = require(layerPath);
        return doc.edit("Parallax of " + doc.name(layer), () -> {
            number(layer, "parallaxx", x, 1f);
            number(layer, "parallaxy", y, 1f);
        });
    }

    MapDocument.Change setOffset(String layerPath, float x, float y) {
        Object layer = require(layerPath);
        return doc.edit("Offset of " + doc.name(layer), () -> {
            number(layer, "offsetx", x, 0f);
            number(layer, "offsety", y, 0f);
        });
    }

    MapDocument.Change setOpacity(String layerPath, float opacity) {
        Object layer = require(layerPath);
        float clamped = Math.max(0f, Math.min(1f, opacity));
        return doc.edit("Opacity of " + doc.name(layer), () -> number(layer, "opacity", clamped, 1f));
    }

    /** Sets the tint ({@code #rrggbb} or {@code #aarrggbb}); null or white removes it. */
    MapDocument.Change setTint(String layerPath, String tint) {
        Object layer = require(layerPath);
        String value = tint == null || tint.isBlank() || tint.equalsIgnoreCase("#ffffff")
                || tint.equalsIgnoreCase("#ffffffff") ? null : tint.toLowerCase(java.util.Locale.ROOT);
        return doc.edit("Tint of " + doc.name(layer), () -> put(layer, "tintcolor", value, "string"));
    }

    private void number(Object layer, String key, float value, float tiledDefault) {
        boolean keepAlways = layer instanceof JsonTree.Node && key.equals("opacity");   // Tiled JSON always has it
        String text = value == tiledDefault && !keepAlways ? null : format(value);
        put(layer, key, text, "number");
    }

    /** Tiled's number text: no trailing ".0". */
    static String format(float value) {
        if (value == (long) value) {
            return Long.toString((long) value);
        }
        return new java.math.BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    private void put(Object node, String key, String value, String type) {
        if (node instanceof XmlTree.Element e && value != null && !e.attrs.containsKey(key)) {
            // place a new attribute where Tiled writes it
            Map<String, String> old = new LinkedHashMap<>(e.attrs);
            e.attrs.clear();
            int rank = TMX_ORDER.indexOf(key);
            boolean placed = false;
            for (Map.Entry<String, String> a : old.entrySet()) {
                int r = TMX_ORDER.indexOf(a.getKey());
                if (!placed && rank >= 0 && r > rank) {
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

    /**
     * Adds a tile layer (empty, the map's size, in the map's first tile layer encoding), an object layer (F-074) or a
     * group.
     */
    MapDocument.Change add(String parentPath, int index, String name, LayerKind kind) {
        if (kind == LayerKind.IMAGE) {
            throw new IllegalArgumentException("Only tile layers, object layers and groups can be added");
        }
        Object parent = parent(parentPath);
        return doc.edit("Add layer " + name, () -> attach(parent, create(name, kind), index));
    }

    private Object create(String name, LayerKind kind) {
        int id = doc.takeLayerId();
        int w = doc.width();
        int h = doc.height();
        String encoding = "csv";
        String compression = null;
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            MapDocument.Grid g = doc.grid(ref);
            encoding = g.encoding;
            compression = g.compression;
            break;
        }
        if (!doc.json()) {
            XmlTree.Element e = new XmlTree.Element(kind == LayerKind.TILES ? "layer"
                    : kind == LayerKind.OBJECTS ? "objectgroup" : "group");
            e.created = true;
            e.attr("id", Integer.toString(id));
            e.attr("name", name);
            if (kind == LayerKind.TILES) {
                e.attr("width", Integer.toString(w));
                e.attr("height", Integer.toString(h));
                XmlTree.Element data = new XmlTree.Element("data");
                data.attr("encoding", encoding);
                if (compression != null) {
                    data.attr("compression", compression);
                }
                // the padding Tiled writes around the data; "0" stands for the data in between
                String padding = encoding.equals("csv") ? "\n0\n" : "\n   0\n  ";
                data.text(padding);
                e.children.add(data);
                MapDocument.Grid grid = new MapDocument.Grid(w, h, new int[w * h], encoding, compression, padding);
                grid.dirty = true;
                e.userData = grid;
            }
            return e;
        }
        JsonTree.Node n = JsonTree.Node.object();
        if (kind == LayerKind.TILES) {
            n.put("data", JsonTree.Node.string(""));
            if (!encoding.equals("csv")) {
                n.put("encoding", JsonTree.Node.string(encoding));
                if (compression != null) {
                    n.put("compression", JsonTree.Node.string(compression));
                }
            }
            n.put("height", JsonTree.Node.number(h));
        }
        if (kind == LayerKind.OBJECTS) {
            n.put("draworder", JsonTree.Node.string("topdown"));
        }
        n.put("id", JsonTree.Node.number(id));
        if (kind == LayerKind.GROUP) {
            n.put("layers", JsonTree.Node.array());
        }
        n.put("name", JsonTree.Node.string(name));
        if (kind == LayerKind.OBJECTS) {
            n.put("objects", JsonTree.Node.array());
        }
        n.put("opacity", JsonTree.Node.number(1));
        n.put("type", JsonTree.Node.string(kind == LayerKind.TILES ? "tilelayer"
                : kind == LayerKind.OBJECTS ? "objectgroup" : "group"));
        n.put("visible", JsonTree.Node.bool(true));
        if (kind == LayerKind.TILES) {
            n.put("width", JsonTree.Node.number(w));
            MapDocument.Grid grid = new MapDocument.Grid(w, h, new int[w * h], encoding, compression,
                    JsonTree.Node.array());
            grid.dirty = true;
            n.userData = grid;
        }
        n.put("x", JsonTree.Node.number(0));
        n.put("y", JsonTree.Node.number(0));
        return n;
    }

    MapDocument.Change remove(String layerPath) {
        Object layer = require(layerPath);
        return doc.edit("Remove layer " + doc.name(layer), () -> detach(doc.parentOf(layer), layer));
    }

    MapDocument.Change rename(String layerPath, String name) {
        Object layer = require(layerPath);
        if (name == null || name.isBlank() || name.contains("/")) {
            throw new IllegalArgumentException("A layer name cannot be empty or contain '/'");
        }
        return doc.edit("Rename layer " + doc.name(layer), () -> MapDocument.setAttr(layer, "name", name, "string"));
    }

    /** Duplicates a tile layer above itself, named "&lt;name&gt; copy", with a new id. */
    MapDocument.Change duplicate(String layerPath) {
        Object layer = require(layerPath);
        if (!(MapDocument.userData(layer) instanceof MapDocument.Grid grid)) {
            throw new IllegalArgumentException("Only tile layers can be duplicated");
        }
        Object parent = doc.parentOf(layer);
        return doc.edit("Duplicate layer " + doc.name(layer), () -> {
            Object copy = MapDocument.copy(layer);
            MapDocument.setAttr(copy, "id", Integer.toString(doc.takeLayerId()), "number");
            MapDocument.setAttr(copy, "name", uniqueName(parent, doc.name(layer) + " copy"), "string");
            MapDocument.Grid g = new MapDocument.Grid(grid.width, grid.height, grid.gids.clone(), grid.encoding,
                    grid.compression, grid.original);
            g.dirty = true;
            MapDocument.userData(copy, g);
            attach(parent, copy, indexIn(parent, layer) + 1);
        });
    }

    private int indexIn(Object parent, Object layer) {
        List<Object> siblings = doc.childLayers(parent);
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i) == layer) {
                return i;
            }
        }
        return siblings.size();
    }

    /** {@code name}, or {@code name 2}, {@code name 3}… so siblings do not share a name. */
    String uniqueName(Object parent, String name) {
        List<String> taken = new ArrayList<>();
        for (Object l : doc.childLayers(parent)) {
            taken.add(doc.name(l));
        }
        String candidate = name;
        for (int i = 2; taken.contains(candidate); i++) {
            candidate = name + " " + i;
        }
        return candidate;
    }
}
