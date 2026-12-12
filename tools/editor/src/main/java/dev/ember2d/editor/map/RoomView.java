package dev.ember2d.editor.map;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.kit.procgen.rooms.Room;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Map tab on a room map (F-074, F-040), without ImGui: whether a map is a room, the connector a drag makes, the
 * room properties ({@code tags}, {@code weight}, {@code min}, {@code max}, {@code difficulty}, {@code empty = floor})
 * and the room's problems as the runtime's {@code Room.fromMap} reports them, plus connectors that are not on the
 * edge of their side.
 */
final class RoomView {

    static final String CONNECTORS = "connectors";
    static final String CHANCE = "chance";
    static final String MARKERS = "markers";
    static final String TERRAIN = "terrain";
    /** The room properties the runtime reads, with their Tiled types. */
    static final Map<String, String> PROPERTIES = new java.util.LinkedHashMap<>();

    static {
        PROPERTIES.put("tags", "string");
        PROPERTIES.put("weight", "float");
        PROPERTIES.put("min", "int");
        PROPERTIES.put("max", "int");
        PROPERTIES.put("difficulty", "float");
    }

    /** A connector rectangle in map pixels (y down, as Tiled stores it) and its side. */
    record Connector(Room.Side side, float x, float y, float width, float height) {
        String sideName() {
            return side.name().toLowerCase(Locale.ROOT);
        }
    }

    private RoomView() {
    }

    /** A room map: it has a {@code connectors} object layer, or lies in a {@code rooms} folder. */
    static boolean isRoomMap(MapDocument doc) {
        Object l = doc.layer(CONNECTORS);
        if (l != null && doc.kind(l) == MapDocument.LayerKind.OBJECTS) {
            return true;
        }
        for (Path p = doc.file().getParent(); p != null; p = p.getParent()) {
            if (p.getFileName() != null && p.getFileName().toString().equals("rooms")) {
                return true;
            }
            if (p.getFileName() != null && p.getFileName().toString().equals("assets")) {
                break;
            }
        }
        return false;
    }

    /**
     * The connector a drag between two map pixels makes: on the edge nearest the drag's middle, one tile deep, as long
     * as the drag along that edge (whole tiles, at least one), inside the map.
     */
    static Connector connectorFor(float x0, float y0, float x1, float y1, int mapWidth, int mapHeight, int tileWidth,
            int tileHeight) {
        float w = mapWidth * (float) tileWidth;
        float h = mapHeight * (float) tileHeight;
        float mx = (x0 + x1) / 2f;
        float my = (y0 + y1) / 2f;
        float left = mx;
        float right = w - mx;
        float top = my;
        float bottom = h - my;
        float min = Math.min(Math.min(left, right), Math.min(top, bottom));
        if (min == left || min == right) {
            int a = clamp((int) Math.floor(Math.min(y0, y1) / tileHeight), 0, mapHeight - 1);
            int b = clamp((int) Math.ceil(Math.max(y0, y1) / tileHeight), a + 1, mapHeight);
            Room.Side side = min == left ? Room.Side.LEFT : Room.Side.RIGHT;
            float x = side == Room.Side.LEFT ? 0f : (mapWidth - 1) * (float) tileWidth;
            return new Connector(side, x, a * (float) tileHeight, tileWidth, (b - a) * (float) tileHeight);
        }
        int a = clamp((int) Math.floor(Math.min(x0, x1) / tileWidth), 0, mapWidth - 1);
        int b = clamp((int) Math.ceil(Math.max(x0, x1) / tileWidth), a + 1, mapWidth);
        // Tiled's y points down: the top edge is the room's "up" side
        Room.Side side = min == top ? Room.Side.UP : Room.Side.DOWN;
        float y = side == Room.Side.UP ? 0f : (mapHeight - 1) * (float) tileHeight;
        return new Connector(side, a * (float) tileWidth, y, (b - a) * (float) tileWidth, tileHeight);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * The room's problems: the runtime's reader on the map as the game loads it, then connectors whose rectangle is
     * not on its side's edge (the reader moves them there).
     *
     * @param runtime the map as the game loads it (the Map tab keeps one in step), or null
     */
    static List<String> problems(MapDocument doc, TiledMap runtime, String roomId) {
        List<String> out = new ArrayList<>();
        if (runtime != null) {
            Room.fromMap(runtime, roomId, out);
        }
        Object layer = doc.layer(CONNECTORS);
        if (layer == null || doc.kind(layer) != MapDocument.LayerKind.OBJECTS) {
            return out;
        }
        ObjectLayerOps ops = new ObjectLayerOps(doc);
        int tw = doc.tileWidth();
        int th = doc.tileHeight();
        float w = doc.width() * (float) tw;
        float h = doc.height() * (float) th;
        for (MapObjectData o : ops.objects(CONNECTORS)) {
            MapObjectData.TypedValue side = o.properties().get("side");
            if (side == null) {
                continue;   // the reader reports it
            }
            String s = side.value().trim().toLowerCase(Locale.ROOT);
            boolean onEdge = switch (s) {
                case "left" -> o.x() < tw;
                case "right" -> o.x() + Math.max(o.width(), 1f) > w - tw;
                case "up" -> o.y() < th;
                case "down" -> o.y() + Math.max(o.height(), 1f) > h - th;
                default -> true;
            };
            if (!onEdge) {
                out.add(roomId + ": connector #" + o.id() + " (" + s + ") is not on the " + s + " edge");
            }
        }
        return out;
    }

    /** The room property's value as the file has it, or null. */
    static String property(MapDocument doc, String name) {
        return MapDocument.property(doc.root(), name);
    }

    /** Whether {@code empty = floor} is set (side-on rooms). */
    static boolean emptyIsFloor(MapDocument doc) {
        return "floor".equals(property(doc, "empty"));
    }

    /**
     * Checks a room property value; returns the value to write (null removes it).
     *
     * @throws IllegalArgumentException when the runtime would not read it
     */
    static String check(String name, String value) {
        String type = PROPERTIES.get(name);
        if (type == null) {
            throw new IllegalArgumentException("Unknown room property " + name);
        }
        if (value == null || value.isBlank()) {
            return null;
        }
        if (name.equals("tags")) {
            List<String> tags = new ArrayList<>();
            for (String t : value.split(",")) {
                if (!t.isBlank()) {
                    tags.add(t.trim());
                }
            }
            return tags.isEmpty() ? null : String.join(",", tags);
        }
        String v = ObjectLayerOps.check(type, value);
        if (name.equals("weight") && Float.parseFloat(v) <= 0f) {
            throw new IllegalArgumentException("weight must be above 0");
        }
        if ((name.equals("min") || name.equals("max")) && Integer.parseInt(v) < 0) {
            throw new IllegalArgumentException(name + " must be 0 or more");
        }
        return v;
    }
}
