package dev.ember2d.tilemap;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A world of rooms (F-079, ADR-030 10A): Tiled's {@code .world} file, each map a {@link WorldRoom} at a place in the
 * world. Rooms whose edges touch are neighbours; each touching stretch is a {@link WorldExit} on both rooms. Doors are
 * objects in a room's map with an {@code exit} property ({@link #doors}). The world file is a {@code json} asset; its
 * maps are found in the manifest by their paths.
 */
@PublicApi
public final class MapWorld {

    /** Door object properties. */
    public static final String EXIT = "exit";
    public static final String TO = "to";
    public static final String TRANSITION = "transition";
    /** The default arrival object's name. */
    public static final String ARRIVE = "arrive";

    private final String source;
    private final float pixelsPerUnit;
    private final List<WorldRoom> rooms;
    private final Map<String, WorldRoom> byName = new LinkedHashMap<>();
    private final Map<WorldRoom, List<WorldExit>> exits = new LinkedHashMap<>();

    private MapWorld(String source, float pixelsPerUnit, List<WorldRoom> rooms) {
        this.source = source;
        this.pixelsPerUnit = pixelsPerUnit;
        this.rooms = Collections.unmodifiableList(new ArrayList<>(rooms));
        for (WorldRoom r : rooms) {
            if (byName.put(r.name(), r) != null) {
                throw new TileMapException(source, "two rooms are named \"" + r.name() + "\" (map file names must "
                        + "differ)");
            }
            exits.put(r, new ArrayList<>());
        }
        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                link(rooms.get(i), rooms.get(j));
            }
        }
        for (List<WorldExit> list : exits.values()) {
            list.sort((a, b) -> a.side() != b.side() ? a.side().compareTo(b.side()) : Float.compare(a.start(), b.start()));
        }
    }

    /**
     * Reads a world file listed in the manifest (as a {@code json} asset).
     *
     * @throws TileMapException for a malformed world or a map the manifest does not list
     */
    public static MapWorld load(Assets assets, String worldAssetId, float pixelsPerUnit) {
        JsonValue json = assets.get(worldAssetId, JsonValue.class);
        return parse(json, assets.path(worldAssetId), assets, pixelsPerUnit);
    }

    /**
     * Reads a world file's JSON; each map's {@code fileName} is resolved against {@code worldPath}'s folder and looked
     * up in the manifest ({@link Assets#ids()} and {@link Assets#path}).
     */
    public static MapWorld parse(JsonValue world, String worldPath, Assets assets, float pixelsPerUnit) {
        checkScale(pixelsPerUnit);
        if (world == null || !world.isObject()) {
            throw new TileMapException(worldPath, "a world file must be a JSON object");
        }
        if (!"world".equals(world.getString("type", "world"))) {
            throw new TileMapException(worldPath, "\"type\" must be \"world\" (was \"" + world.getString("type")
                    + "\")");
        }
        if (world.has("patterns") && world.get("patterns").size > 0) {
            throw new TileMapException(worldPath, "world \"patterns\" are not supported; list the maps under \"maps\"");
        }
        JsonValue maps = world.get("maps");
        if (maps == null || !maps.isArray() || maps.size == 0) {
            throw new TileMapException(worldPath, "\"maps\" must list at least one map");
        }
        Map<String, String> idsByPath = new LinkedHashMap<>();
        for (String id : assets.ids()) {
            idsByPath.putIfAbsent(normalize(assets.path(id)), id);
        }
        String folder = folder(worldPath);
        Builder b = builder(pixelsPerUnit).source(worldPath);
        int index = 0;
        for (JsonValue m = maps.child; m != null; m = m.next, index++) {
            String file = m.getString("fileName", null);
            if (file == null || file.isBlank()) {
                throw new TileMapException(worldPath, "maps[" + index + "]: \"fileName\" missing");
            }
            for (String key : new String[] {"x", "y", "width", "height"}) {
                if (!m.has(key) || !m.get(key).isNumber()) {
                    throw new TileMapException(worldPath, "maps[" + index + "] " + file + ": \"" + key
                            + "\" must be a number");
                }
            }
            String path = normalize(folder.isEmpty() ? file : folder + "/" + file);
            String id = idsByPath.get(path);
            if (id == null) {
                throw new TileMapException(worldPath, "maps[" + index + "]: " + path + " is not in the asset manifest "
                        + "(add it as a map, in its own group)");
            }
            b.room(name(file), id, m.getInt("x"), m.getInt("y"), m.getInt("width"), m.getInt("height"));
        }
        return b.build();
    }

    /** A world made in code (generated worlds, tests). */
    public static Builder builder(float pixelsPerUnit) {
        checkScale(pixelsPerUnit);
        return new Builder(pixelsPerUnit);
    }

    /** Where the world came from, for messages. */
    public String source() {
        return source;
    }

    public float pixelsPerUnit() {
        return pixelsPerUnit;
    }

    /** The rooms in file order. */
    public List<WorldRoom> rooms() {
        return rooms;
    }

    /** The room with this name, or null. */
    public WorldRoom room(String name) {
        return byName.get(name);
    }

    /** The room at a world point, or null. */
    public WorldRoom roomAt(float worldX, float worldY) {
        for (WorldRoom r : rooms) {
            if (r.contains(worldX, worldY)) {
                return r;
            }
        }
        return null;
    }

    /** The room's edge exits, by side (LEFT, RIGHT, UP, DOWN), then along the edge. */
    public List<WorldExit> exits(WorldRoom room) {
        List<WorldExit> list = exits.get(room);
        return list == null ? List.of() : Collections.unmodifiableList(list);
    }

    /** The exit on a side of the room at a position along the edge (local world units), or null (a wall). */
    public WorldExit exitAt(WorldRoom room, WorldExit.Side side, float along) {
        List<WorldExit> list = exits.get(room);
        if (list != null) {
            for (WorldExit e : list) {
                if (e.side() == side && e.covers(along)) {
                    return e;
                }
            }
        }
        return null;
    }

    /** The rooms that share an edge with this one, each once. */
    public List<WorldRoom> neighbours(WorldRoom room) {
        List<WorldRoom> out = new ArrayList<>();
        for (WorldExit e : exits(room)) {
            if (!out.contains(e.to())) {
                out.add(e.to());
            }
        }
        return out;
    }

    /** A room-local position (world units from its bottom-left corner) as a world position. */
    public Vector2 toWorld(WorldRoom room, float localX, float localY, Vector2 out) {
        return out.set(room.x() + localX, room.y() + localY);
    }

    /** A world position in a room's local coordinates. */
    public Vector2 toLocal(WorldRoom room, float worldX, float worldY, Vector2 out) {
        return out.set(worldX - room.x(), worldY - room.y());
    }

    /**
     * The doors of a room's map: objects with an {@code exit} property (on any object layer). Point objects get a
     * one-tile square around the point.
     */
    public static List<WorldDoor> doors(WorldRoom room, TileMap map) {
        List<WorldDoor> out = new ArrayList<>();
        for (MapLayer layer : map.tiled().getLayers()) {
            collectDoors(layer, map, out);
        }
        return out;
    }

    private static void collectDoors(MapLayer layer, TileMap map, List<WorldDoor> out) {
        if (layer instanceof com.badlogic.gdx.maps.MapGroupLayer group) {
            for (MapLayer child : group.getLayers()) {
                collectDoors(child, map, out);
            }
            return;
        }
        // world units per map pixel
        float unit = map.tileWidth() / map.tiled().getProperties().get("tilewidth", 1, Integer.class);
        for (MapObject o : layer.getObjects()) {
            MapProperties p = o.getProperties();
            Object exit = p.get(EXIT);
            if (!(exit instanceof String target) || target.isBlank()) {
                continue;
            }
            Rectangle area;
            if (o instanceof RectangleMapObject r && r.getRectangle().width > 0f) {
                Rectangle px = r.getRectangle();
                area = new Rectangle(px.x * unit, px.y * unit, px.width * unit, px.height * unit);
            } else {
                float x = p.get("x", 0f, Float.class) * unit;
                float y = p.get("y", 0f, Float.class) * unit;
                area = new Rectangle(x - map.tileWidth() / 2f, y - map.tileHeight() / 2f, map.tileWidth(),
                        map.tileHeight());
            }
            out.add(new WorldDoor(o.getName(), area, target, p.get(TO, null, String.class),
                    p.get(TRANSITION, "fade", String.class)));
        }
    }

    /** A world built in code. */
    public static final class Builder {
        private final float pixelsPerUnit;
        private final List<WorldRoom> rooms = new ArrayList<>();
        private String source = "world (built in code)";

        private Builder(float pixelsPerUnit) {
            this.pixelsPerUnit = pixelsPerUnit;
        }

        /** The name used in messages. */
        public Builder source(String name) {
            source = Objects.requireNonNull(name, "name");
            return this;
        }

        /**
         * A room; position and size in pixels as Tiled's world file has them (y down).
         *
         * @throws TileMapException for a size not above 0
         */
        public Builder room(String name, String mapId, int x, int y, int width, int height) {
            if (width <= 0 || height <= 0) {
                throw new TileMapException(source, "room \"" + name + "\": size must be > 0 (was " + width + "x"
                        + height + ")");
            }
            rooms.add(new WorldRoom(Objects.requireNonNull(name, "name"), Objects.requireNonNull(mapId, "mapId"), x, y,
                    width, height, x / pixelsPerUnit, -(y + height) / pixelsPerUnit, width / pixelsPerUnit,
                    height / pixelsPerUnit));
            return this;
        }

        public MapWorld build() {
            if (rooms.isEmpty()) {
                throw new TileMapException(source, "a world needs at least one room");
            }
            return new MapWorld(source, pixelsPerUnit, rooms);
        }
    }

    // ---- geometry -------------------------------------------------------------------------------------------

    /** Adds the exits between two rooms if their edges touch over a length (pixels, y down). */
    private void link(WorldRoom a, WorldRoom b) {
        float ppu = pixelsPerUnit;
        // a's right edge on b's left edge, or the other way
        if (a.pixelX() + a.pixelWidth() == b.pixelX() || b.pixelX() + b.pixelWidth() == a.pixelX()) {
            int top = Math.max(a.pixelY(), b.pixelY());
            int bottom = Math.min(a.pixelY() + a.pixelHeight(), b.pixelY() + b.pixelHeight());
            if (bottom > top) {
                boolean aLeft = a.pixelX() + a.pixelWidth() == b.pixelX();
                add(a, aLeft ? WorldExit.Side.RIGHT : WorldExit.Side.LEFT, alongVertical(a, top, bottom, ppu), b);
                add(b, aLeft ? WorldExit.Side.LEFT : WorldExit.Side.RIGHT, alongVertical(b, top, bottom, ppu), a);
            }
        }
        if (a.pixelY() + a.pixelHeight() == b.pixelY() || b.pixelY() + b.pixelHeight() == a.pixelY()) {
            int left = Math.max(a.pixelX(), b.pixelX());
            int right = Math.min(a.pixelX() + a.pixelWidth(), b.pixelX() + b.pixelWidth());
            if (right > left) {
                boolean aAbove = a.pixelY() + a.pixelHeight() == b.pixelY();   // y down: a is above b
                add(a, aAbove ? WorldExit.Side.DOWN : WorldExit.Side.UP,
                        new float[] {(left - a.pixelX()) / ppu, (right - a.pixelX()) / ppu}, b);
                add(b, aAbove ? WorldExit.Side.UP : WorldExit.Side.DOWN,
                        new float[] {(left - b.pixelX()) / ppu, (right - b.pixelX()) / ppu}, a);
            }
        }
    }

    /** A vertical stretch [top, bottom) in pixels (y down) as local world units from the room's bottom (y up). */
    private static float[] alongVertical(WorldRoom r, int top, int bottom, float ppu) {
        int roomBottom = r.pixelY() + r.pixelHeight();
        return new float[] {(roomBottom - bottom) / ppu, (roomBottom - top) / ppu};
    }

    private void add(WorldRoom from, WorldExit.Side side, float[] range, WorldRoom to) {
        exits.get(from).add(new WorldExit(from, side, range[0], range[1], to));
    }

    private static void checkScale(float pixelsPerUnit) {
        if (!(pixelsPerUnit > 0f) || Float.isInfinite(pixelsPerUnit)) {
            throw new IllegalArgumentException("pixelsPerUnit must be > 0 (was " + pixelsPerUnit + ")");
        }
    }

    private static String name(String file) {
        String base = file.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        int dot = base.lastIndexOf('.');
        return dot > 0 ? base.substring(0, dot) : base;
    }

    private static String folder(String path) {
        String p = path.replace('\\', '/');
        int slash = p.lastIndexOf('/');
        return slash < 0 ? "" : p.substring(0, slash);
    }

    static String normalize(String path) {
        List<String> parts = new ArrayList<>();
        for (String s : path.replace('\\', '/').split("/")) {
            if (s.isEmpty() || s.equals(".")) {
                continue;
            }
            if (s.equals("..") && !parts.isEmpty() && !parts.get(parts.size() - 1).equals("..")) {
                parts.remove(parts.size() - 1);
            } else {
                parts.add(s);
            }
        }
        return String.join("/", parts);
    }
}
