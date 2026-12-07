package dev.ember2d.editor.map;

import dev.ember2d.editor.map.MapDocument.Tileset;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Per-tile data of a map's tilesets for the palette (F-056): properties (read-only), animations, and the collision
 * flags F-009 reads ({@code solid}, {@code oneWay}) as editable booleans. A flag is written as Tiled writes a bool
 * property and removed when cleared, along with a {@code <tile>} that is left empty. Other tile data is kept.
 */
final class TilesetProperties {

    static final String SOLID = "solid";
    static final String ONE_WAY = "oneWay";

    /** One animation frame: the local tile id and its duration in milliseconds. */
    record Frame(int tileId, int duration) {
    }

    private TilesetProperties() {
    }

    /** The tile's {@code <tile>} element or {@code tiles} entry, or null. */
    static Object tile(MapDocument doc, Tileset tileset, int localId) {
        Object ts = doc.tilesetNode(tileset);
        for (Object t : tiles(ts)) {
            String id = MapDocument.attr(t, "id");
            if (id != null && (int) Double.parseDouble(id) == localId) {
                return t;
            }
        }
        return null;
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

    static Map<String, String> properties(MapDocument doc, Tileset tileset, int localId) {
        Object t = tile(doc, tileset, localId);
        return t == null ? Map.of() : MapDocument.properties(t);
    }

    /** Whether a flag is set: the runtime reads a bool {@code true} (F-009). */
    static boolean flag(MapDocument doc, Tileset tileset, int localId, String name) {
        Object t = tile(doc, tileset, localId);
        String v = t == null ? null : MapDocument.property(t, name);
        return "true".equals(v);
    }

    static List<Frame> animation(MapDocument doc, Tileset tileset, int localId) {
        Object t = tile(doc, tileset, localId);
        List<Frame> out = new ArrayList<>();
        if (t instanceof XmlTree.Element e) {
            XmlTree.Element anim = e.child("animation");
            if (anim != null) {
                for (XmlTree.Element f : anim.elements()) {
                    out.add(new Frame(Integer.parseInt(f.attrOr("tileid", "0")), Integer.parseInt(f.attrOr("duration", "0"))));
                }
            }
        } else if (t instanceof JsonTree.Node n) {
            JsonTree.Node anim = n.get("animation");
            if (anim != null && anim.items != null) {
                for (JsonTree.Node f : anim.items) {
                    out.add(new Frame((int) f.number("tileid", 0), (int) f.number("duration", 0)));
                }
            }
        }
        return out;
    }

    /** Sets or clears a bool flag on a tile; an undoable change, already applied. */
    static MapDocument.Change setFlag(MapDocument doc, Tileset tileset, int localId, String name, boolean value) {
        String label = (value ? "Set " : "Clear ") + name + " on tile " + localId;
        Runnable edit = () -> {
            Object ts = doc.tilesetNode(tileset);
            int depth = tileset.file() != null ? 0 : 1;
            Object t = tile(doc, tileset, localId);
            if (!value) {
                if (t == null) {
                    return;
                }
                MapDocument.setProperty(t, name, "bool", null, depth + 1);
                if (empty(t)) {
                    removeTile(ts, t);
                }
                return;
            }
            if (t == null) {
                t = addTile(ts, localId, depth);
            }
            MapDocument.setProperty(t, name, "bool", "true", depth + 1);
        };
        return tileset.file() != null ? doc.editTileset(label, tileset.file(), edit) : doc.edit(label, edit);
    }

    private static boolean empty(Object t) {
        if (t instanceof XmlTree.Element e) {
            return e.elements().isEmpty();
        }
        return ((JsonTree.Node) t).fields.size() == 1;   // only "id"
    }

    private static void removeTile(Object ts, Object t) {
        if (ts instanceof XmlTree.Element e) {
            e.remove((XmlTree.Element) t);
        } else {
            JsonTree.Node n = (JsonTree.Node) ts;
            JsonTree.Node arr = n.get("tiles");
            arr.items.removeIf(x -> x == t);
            if (arr.items.isEmpty()) {
                n.put("tiles", null);
            }
        }
    }

    /** Adds an empty tile entry in id order, where Tiled writes it. */
    private static Object addTile(Object ts, int localId, int depth) {
        if (ts instanceof XmlTree.Element e) {
            XmlTree.Element tile = new XmlTree.Element("tile");
            tile.created = true;
            tile.attr("id", Integer.toString(localId));
            List<XmlTree.Element> elements = e.elements();
            int at = -1;
            int lastTile = -1;
            int wangsets = -1;
            for (int i = 0; i < elements.size(); i++) {
                XmlTree.Element c = elements.get(i);
                if (c.name.equals("tile")) {
                    lastTile = i;
                    if (at < 0 && Integer.parseInt(c.attrOr("id", "0")) > localId) {
                        at = i;
                    }
                } else if (c.name.equals("wangsets") && wangsets < 0) {
                    wangsets = i;
                }
            }
            if (at < 0) {
                at = lastTile >= 0 ? lastTile + 1 : wangsets >= 0 ? wangsets : elements.size();
            }
            e.insert(at, tile, depth);
            return tile;
        }
        JsonTree.Node n = (JsonTree.Node) ts;
        JsonTree.Node arr = n.get("tiles");
        if (arr == null) {
            arr = JsonTree.Node.array();
            n.put("tiles", arr);
        }
        JsonTree.Node tile = JsonTree.Node.object();
        tile.put("id", JsonTree.Node.number(localId));
        int at = arr.items.size();
        for (int i = 0; i < arr.items.size(); i++) {
            if (arr.items.get(i).number("id", 0) > localId) {
                at = i;
                break;
            }
        }
        arr.items.add(at, tile);
        return tile;
    }
}
