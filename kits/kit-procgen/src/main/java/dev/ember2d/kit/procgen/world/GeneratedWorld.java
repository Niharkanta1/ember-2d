package dev.ember2d.kit.procgen.world;

import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A world made by {@link RoomsWorld} (F-080): the planned rooms with their grids and objects (it is the world's
 * {@link RoomGrids}), the {@link MapWorld}, the progression check's result, and room maps built for play or export.
 */
@PublicApi
public final class GeneratedWorld implements RoomGrids {

    private final RoomsWorld.Params params;
    private final long seed;
    private final long attemptSeed;
    private final int attempts;
    private final List<RoomsWorld.PlannedRoom> rooms;
    private final List<RoomsWorld.Connection> connections;
    private final Map<String, RoomsWorld.PlannedRoom> byName = new LinkedHashMap<>();
    private final Map<String, List<RoomObject>> objects = new HashMap<>();
    private final MapWorld world;
    ProgressionCheck.Result result;

    GeneratedWorld(RoomsWorld.Params params, long seed, long attemptSeed, int attempts,
            List<RoomsWorld.PlannedRoom> rooms, List<RoomsWorld.Connection> connections) {
        this.params = params;
        this.seed = seed;
        this.attemptSeed = attemptSeed;
        this.attempts = attempts;
        this.rooms = Collections.unmodifiableList(rooms);
        this.connections = Collections.unmodifiableList(connections);
        for (RoomsWorld.PlannedRoom r : rooms) {
            byName.put(r.name, r);
        }
        world = world(params.tileSize);
    }

    public RoomsWorld.Params params() {
        return params;
    }

    /** The seed asked for. */
    public long seed() {
        return seed;
    }

    /** The seed of the attempt that worked. */
    public long attemptSeed() {
        return attemptSeed;
    }

    public int attempts() {
        return attempts;
    }

    /** The rooms; the first is the start. */
    public List<RoomsWorld.PlannedRoom> rooms() {
        return rooms;
    }

    public List<RoomsWorld.Connection> connections() {
        return connections;
    }

    /** A room by name, or null. */
    public RoomsWorld.PlannedRoom room(String name) {
        return byName.get(name);
    }

    public String startRoom() {
        return rooms.get(0).name;
    }

    public String goalRoom() {
        for (RoomsWorld.PlannedRoom r : rooms) {
            if (r.pathIndex == params.length - 1) {
                return r.name;
            }
        }
        throw new IllegalStateException("no goal room");
    }

    /** The world with one cell per world unit (as the check sees it). */
    public MapWorld world() {
        return world;
    }

    /** The world for play: map asset IDs {@code gen.<room>}, positions in pixels at the game's scale. */
    public MapWorld world(float pixelsPerUnit) {
        MapWorld.Builder b = MapWorld.builder(pixelsPerUnit).source("generated world (seed " + seed + ")");
        int pw = params.screenWidth * params.tileSize;
        int ph = params.screenHeight * params.tileSize;
        for (RoomsWorld.PlannedRoom r : rooms) {
            b.room(r.name, "gen." + r.name, r.gx * pw, r.gy * ph, r.sw * pw, r.sh * ph);
        }
        return b.build();
    }

    /** The progression check of the world: clean, with the order of discovery. */
    public ProgressionCheck.Result progression() {
        return result;
    }

    /** A fingerprint of the rooms' places, cells and objects (equal on every platform for the same seed). */
    public long checksum() {
        long h = Checksum.START;
        for (RoomsWorld.PlannedRoom r : rooms) {
            h = Checksum.add(h, r.name);
            h = Checksum.add(h, r.gx);
            h = Checksum.add(h, r.gy);
            h = Checksum.add(h, r.sw);
            h = Checksum.add(h, r.sh);
            for (int c : r.grid.cells()) {
                h = Checksum.add(h, c);
            }
            h = r.objects.checksum(h);
        }
        for (RoomsWorld.Connection c : connections) {
            h = Checksum.add(h, c.a());
            h = Checksum.add(h, c.b());
            h = Checksum.add(h, c.shared());
            h = Checksum.add(h, c.lock() == null ? "" : c.lock());
        }
        return h;
    }

    // ---- RoomGrids ----

    @Override
    public IntGrid grid(WorldRoom room) {
        return planned(room).grid;
    }

    @Override
    public CellKinds kinds(WorldRoom room) {
        return MAP_KINDS;
    }

    @Override
    public List<RoomObject> objects(WorldRoom room) {
        return objects.computeIfAbsent(room.name(), n -> {
            List<RoomObject> out = new java.util.ArrayList<>();
            for (PlacedObjects.PlacedObject o : planned(room).objects.all()) {
                Map<String, String> props = new LinkedHashMap<>();
                props.put("type", o.type);
                for (ObjectMap.Entry<String, Object> e : o.properties.entries()) {
                    props.put(e.key, String.valueOf(e.value));
                }
                out.add(new RoomObject(o.name, o.x, o.y, 0f, 0f, props));
            }
            return Collections.unmodifiableList(out);
        });
    }

    private RoomsWorld.PlannedRoom planned(WorldRoom room) {
        RoomsWorld.PlannedRoom r = byName.get(room.name());
        if (r == null) {
            throw new IllegalArgumentException("not a room of this world: " + room.name());
        }
        return r;
    }

    // ---- maps ----

    /**
     * A room's Tiled map: walls on the {@value TileMap#COLLISION_LAYER} layer (solid), platforms on
     * {@code platforms} (give that tile {@code oneWay = true} in the tileset), objects on {@code objects} (pickups,
     * the goal) and {@code markers} (start, gates; not spawned). Build it on the render thread.
     *
     * @param tiles the loaded map whose tilesets the tile IDs refer to
     */
    public TiledMap tiledMap(String room, TiledMap tiles, int wallTile, int platformTile) {
        RoomsWorld.PlannedRoom r = byName.get(room);
        if (r == null) {
            throw new IllegalArgumentException("no room " + room);
        }
        int w = r.grid.width();
        int h = r.grid.height();
        TileLayers layers = new TileLayers(w, h);
        TileLayers.Layer walls = layers.layer(TileMap.COLLISION_LAYER);
        TileLayers.Layer platforms = layers.layer("platforms");
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int k = r.grid.get(x, y);
                if (k == RoomsWorld.WALL) {
                    walls.set(x, y, wallTile);
                } else if (k == RoomsWorld.PLATFORM) {
                    platforms.set(x, y, platformTile);
                }
            }
        }
        return MapBuilder.build(w, h, params.tileSize, layers, r.objects, tiles);
    }
}
