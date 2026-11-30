package dev.ember2d.kit.procgen.rooms;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A prebuilt room (F-040), read from a small Tiled map: its cells (wall where a tile is {@code solid} or has
 * {@code kind = wall}, floor where any other tile is, a chance cell where a tile of the {@code chance} layer has a
 * {@code chance} property, empty elsewhere), its tile layers (global ids of the same tileset as the level's tile
 * source, so use one tileset for all rooms), its objects, and its connectors: rectangles on the object layer
 * {@code connectors} along an edge, with {@code side} {@code left}, {@code right}, {@code up} or {@code down}. Map
 * properties: {@code tags} (comma separated: start, exit, boss, treasure, shop, ...), {@code weight}, {@code min},
 * {@code max}, {@code difficulty}, and {@code empty = floor} to make cells without a tile floor (side-on rooms where
 * no tile is air) instead of leaving the level's cell as it was.
 */
@PublicApi
public final class Room {

    public static final byte EMPTY = 0;
    public static final byte FLOOR = 1;
    public static final byte WALL = 2;
    public static final byte CHANCE = 3;

    /** Which edge a connector is on. */
    public enum Side {
        LEFT, RIGHT, UP, DOWN;

        public Side opposite() {
            return switch (this) {
                case LEFT -> RIGHT;
                case RIGHT -> LEFT;
                case UP -> DOWN;
                case DOWN -> UP;
            };
        }
    }

    /** A doorway on an edge: cells from (x, y) along the edge, {@code width} long. */
    public static final class Connector {
        public final Side side;
        public final int x;
        public final int y;
        public final int width;

        public Connector(Side side, int x, int y, int width) {
            this.side = side;
            this.x = x;
            this.y = y;
            this.width = width;
        }
    }

    /** An object of the room, in room cells. */
    public static final class RoomObject {
        public final String type;
        public final String name;
        public final String layer;
        public final float x;
        public final float y;
        public final ObjectMap<String, Object> properties = new ObjectMap<>();

        RoomObject(String type, String name, String layer, float x, float y) {
            this.type = type;
            this.name = name;
            this.layer = layer;
            this.x = x;
            this.y = y;
        }
    }

    final String id;
    final int width;
    final int height;
    final byte[] cells;
    final float[] chance;
    final Array<String> layerNames = new Array<>();
    final Array<int[]> layerGids = new Array<>();
    final Array<ObjectMap<String, String>> layerProps = new Array<>();
    final Array<Connector> connectors = new Array<>();
    final Array<RoomObject> objects = new Array<>();
    final List<String> tags = new ArrayList<>();
    float weight = 1f;
    int min;
    int max = Integer.MAX_VALUE;
    float difficulty;

    Room(String id, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
        cells = new byte[width * height];
        chance = new float[width * height];
    }

    public String id() {
        return id;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** The cell at (x, y) of the room: {@link #EMPTY}, {@link #FLOOR}, {@link #WALL} or {@link #CHANCE}. */
    public byte cell(int x, int y) {
        return cells[y * width + x];
    }

    public Array<Connector> connectors() {
        return connectors;
    }

    public List<String> tags() {
        return tags;
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }

    public float weight() {
        return weight;
    }

    public float difficulty() {
        return difficulty;
    }

    /** Whether the room has a connector on a side. */
    public boolean opens(Side side) {
        for (Connector c : connectors) {
            if (c.side == side) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reads a room from a Tiled map.
     *
     * @param problems where problems are added (with the room's id)
     */
    public static Room fromMap(TiledMap map, String id, List<String> problems) {
        MapProperties mp = map.getProperties();
        int w = mp.get("width", 0, Integer.class);
        int h = mp.get("height", 0, Integer.class);
        int tw = mp.get("tilewidth", 16, Integer.class);
        int th = mp.get("tileheight", 16, Integer.class);
        Room room = new Room(id, Math.max(1, w), Math.max(1, h));
        String tags = mp.get("tags", "", String.class);
        for (String t : tags.split(",")) {
            if (!t.isBlank()) {
                room.tags.add(t.trim());
            }
        }
        room.weight = number(mp.get("weight"), 1f);
        room.min = (int) number(mp.get("min"), 0f);
        room.max = (int) number(mp.get("max"), Integer.MAX_VALUE);
        room.difficulty = number(mp.get("difficulty"), 0f);
        for (MapLayer layer : map.getLayers()) {
            if (layer instanceof TiledMapTileLayer tiles) {
                boolean chanceLayer = "chance".equals(layer.getName());
                int[] gids = new int[room.width * room.height];
                for (int y = 0; y < Math.min(h, tiles.getHeight()); y++) {
                    for (int x = 0; x < Math.min(w, tiles.getWidth()); x++) {
                        TiledMapTileLayer.Cell cell = tiles.getCell(x, y);
                        TiledMapTile tile = cell == null ? null : cell.getTile();
                        if (tile == null) {
                            continue;
                        }
                        int i = y * room.width + x;
                        MapProperties tp = tile.getProperties();
                        if (chanceLayer) {
                            room.cells[i] = CHANCE;
                            room.chance[i] = number(tp.get("chance"), 0.5f);
                            continue;
                        }
                        gids[i] = tile.getId();
                        Object kind = tp.get("kind");
                        boolean wall = Boolean.TRUE.equals(tp.get("solid")) || "wall".equals(kind);
                        if (wall) {
                            room.cells[i] = WALL;
                        } else if (room.cells[i] == EMPTY) {
                            room.cells[i] = FLOOR;
                        }
                    }
                }
                if (!chanceLayer) {
                    room.layerNames.add(layer.getName());
                    room.layerGids.add(gids);
                    ObjectMap<String, String> props = new ObjectMap<>();
                    Iterator<String> keys = layer.getProperties().getKeys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        props.put(k, String.valueOf(layer.getProperties().get(k)));
                    }
                    room.layerProps.add(props);
                }
            } else if ("connectors".equals(layer.getName())) {
                for (MapObject o : layer.getObjects()) {
                    connector(room, o, tw, th, problems);
                }
            } else {
                for (MapObject o : layer.getObjects()) {
                    MapProperties op = o.getProperties();
                    String type = op.get("type", String.class);
                    if (type == null) {
                        continue;
                    }
                    RoomObject ro = new RoomObject(type, o.getName(), layer.getName(),
                            number(op.get("x"), 0f) / tw, number(op.get("y"), 0f) / th);
                    Iterator<String> keys = op.getKeys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (!List.of("id", "x", "y", "width", "height", "type", "rotation", "gid").contains(k)) {
                            ro.properties.put(k, op.get(k));
                        }
                    }
                    room.objects.add(ro);
                }
            }
        }
        if ("floor".equals(mp.get("empty", String.class))) {
            for (int i = 0; i < room.cells.length; i++) {
                if (room.cells[i] == EMPTY) {
                    room.cells[i] = FLOOR;   // side-on rooms: no tile is air, not "leave as it was"
                }
            }
        }
        if (room.connectors.size == 0) {
            problems.add(id + ": no connectors (an object layer \"connectors\" with rectangles on the edges)");
        }
        return room;
    }

    private static void connector(Room room, MapObject o, int tw, int th, List<String> problems) {
        String sideName = o.getProperties().get("side", String.class);
        Side side;
        try {
            side = Side.valueOf(sideName == null ? "" : sideName.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            problems.add(room.id + ": a connector needs \"side\": left, right, up or down (was " + sideName + ")");
            return;
        }
        Rectangle r = o instanceof RectangleMapObject rect ? rect.getRectangle()
                : new Rectangle(number(o.getProperties().get("x"), 0f), number(o.getProperties().get("y"), 0f),
                        number(o.getProperties().get("width"), 0f), number(o.getProperties().get("height"), 0f));
        int x = Math.round(r.x / tw);
        int y = Math.round(r.y / th);
        int along = side == Side.LEFT || side == Side.RIGHT ? Math.round(r.height / th) : Math.round(r.width / tw);
        along = Math.max(1, along);
        switch (side) {
            case LEFT -> x = 0;
            case RIGHT -> x = room.width - 1;
            case DOWN -> y = 0;
            case UP -> y = room.height - 1;
        }
        int end = side == Side.LEFT || side == Side.RIGHT ? y + along : x + along;
        int limit = side == Side.LEFT || side == Side.RIGHT ? room.height : room.width;
        if ((side == Side.LEFT || side == Side.RIGHT ? y : x) < 0 || end > limit) {
            problems.add(room.id + ": a " + sideName + " connector runs off the edge");
            return;
        }
        room.connectors.add(new Connector(side, x, y, along));
    }

    private static float number(Object v, float fallback) {
        if (v instanceof Number n) {
            return n.floatValue();
        }
        if (v instanceof String s) {
            try {
                return Float.parseFloat(s);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }
}
