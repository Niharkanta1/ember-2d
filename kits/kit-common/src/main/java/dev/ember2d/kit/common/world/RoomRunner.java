package dev.ember2d.kit.common.world;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.app.EngineContext;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.EntityRef;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapException;
import dev.ember2d.tilemap.WorldDoor;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.List;
import java.util.Objects;

/**
 * Plays a {@link MapWorld} in one scene, one room at a time (F-079). Each room uses its own local coordinates (0, 0
 * at its bottom-left): entering a room builds its {@link TileMap}, adds its collision grid, spawns its objects and
 * moves the player (an entity the game made once, kept across rooms) to the arrival point.
 *
 * <p>Call {@link #update(float)} every frame with the unscaled delta (it also runs while game time is paused). When
 * the player's position passes a room edge where the world has a neighbour, the runner scrolls to that room; doors
 * (objects with an {@code exit} property) are taken with {@link #useDoor()}. During a transition {@link #busy()} is
 * true and game time is paused.
 *
 * <p>With {@link #manageGroups(boolean)} on (the default, ADR-030 decision 11A / F-079 decision 2A) each room map is in
 * an asset group named by its map asset ID: after a room is entered the groups of its neighbours and door targets
 * start loading, and groups of rooms farther away are unloaded.
 */
@PublicApi
public final class RoomRunner {

    /** Entities with this tag survive leaving the room they were spawned in. */
    public static final String PERSISTENT = "persistent";

    private static final Log LOG = Log.get("world");

    private enum Phase { NONE, LOADING, SCROLL, FADE_OUT, FADE_IN }

    private final Assets assets;
    private final Time time;
    private final World world;
    private final Collision collision;
    private final MapWorld map;
    private final int player;
    private final RoomListener listener;
    private RoomSpawner spawner = (w, m) -> new IntArray();
    private RoomMaps maps;
    private boolean manageGroups = true;
    private float scrollSeconds = 0.4f;
    private float fadeSeconds = 0.3f;
    private int collisionLayer;
    private CameraRig rig;
    private CameraFollow follow;
    private Gates gates;
    private final java.util.Map<String, RoomGating> gating = new java.util.HashMap<>();
    private String blockedLock;

    private WorldRoom room;
    private TileMap tiles;
    private TileGrid grid;
    private final IntArray spawned = new IntArray();
    private List<WorldDoor> doors = List.of();
    private final WorldProgress progress = new WorldProgress();
    private final ObjectMap<String, AsyncLoad> groups = new ObjectMap<>();
    private final Rectangle bounds = new Rectangle();

    private Phase phase = Phase.NONE;
    private float t;
    private boolean wasPaused;
    private float cover;
    private RoomTransition pendingHow;
    private WorldRoom pendingRoom;
    private float pendingX;
    private float pendingY;
    private WorldDoor pendingDoor;
    private WorldRoom oldRoom;
    private TileMap oldTiles;
    private float[] oldOffsets;
    private EntityRef followTarget;
    private final Vector2 camFrom = new Vector2();
    private final Vector2 camTo = new Vector2();
    private final Vector2 tmp = new Vector2();

    /**
     * A runner using the context's assets, time and prefabs ({@link MapSpawner} spawns room objects) and the
     * renderer's camera rig.
     */
    public RoomRunner(EngineContext context, World world, Collision collision, MapWorld map, int player,
            RoomListener listener) {
        this(context.assets(), context.time(), world, collision, map, player, listener);
        MapSpawner mapSpawner = new MapSpawner(context.prefabs());
        this.spawner = mapSpawner::spawn;
    }

    /** A runner from its parts; it spawns nothing until {@link #spawner(RoomSpawner)} is set. */
    public RoomRunner(Assets assets, Time time, World world, Collision collision, MapWorld map, int player,
            RoomListener listener) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.time = Objects.requireNonNull(time, "time");
        this.world = Objects.requireNonNull(world, "world");
        this.collision = Objects.requireNonNull(collision, "collision");
        this.map = Objects.requireNonNull(map, "map");
        this.player = player;
        this.listener = Objects.requireNonNull(listener, "listener");
        this.maps = r -> TileMap.load(assets, r.mapId(), map.pixelsPerUnit());
    }

    /** Where room maps come from; the default loads each room's map asset. Returns this. */
    public RoomRunner maps(RoomMaps roomMaps) {
        this.maps = Objects.requireNonNull(roomMaps, "roomMaps");
        return this;
    }

    /**
     * Turns on gating (F-080): edges and doors whose {@code requires} the player's {@link Gates} do not meet refuse
     * the player ({@link RoomListener#exitBlocked}); walking into a pickup's area ({@code grants}) gives its names,
     * destroys the entities spawned inside that area and tells {@link RoomListener#granted}; taken pickups are not
     * spawned again. An edge gate is an object with {@code requires} (and no {@code exit} or {@code grants}) within
     * one tile of a room edge, in either room's map. Returns this.
     */
    public RoomRunner gates(Gates playerGates) {
        this.gates = Objects.requireNonNull(playerGates, "gates");
        return this;
    }

    /** The gates, or null when gating is off. */
    public Gates gates() {
        return gates;
    }

    /** What spawns a room's objects. Returns this. */
    public RoomRunner spawner(RoomSpawner roomSpawner) {
        this.spawner = Objects.requireNonNull(roomSpawner, "roomSpawner");
        return this;
    }

    /** Whether each room map has its own asset group, loaded and unloaded by the runner (default true). */
    public RoomRunner manageGroups(boolean manage) {
        this.manageGroups = manage;
        return this;
    }

    /** The camera the runner keeps inside the room and slides during scrolls; without one, scrolls cut. */
    public RoomRunner camera(CameraRig cameraRig, CameraFollow cameraFollow) {
        this.rig = cameraRig;
        this.follow = cameraFollow;
        return this;
    }

    /** Seconds a scroll takes (default 0.4). Returns this. */
    public RoomRunner scrollSeconds(float seconds) {
        this.scrollSeconds = Math.max(0f, seconds);
        return this;
    }

    /** Seconds the cover takes to fade in, and again to fade out (default 0.3). Returns this. */
    public RoomRunner fadeSeconds(float seconds) {
        this.fadeSeconds = Math.max(0f, seconds);
        return this;
    }

    /** The collision layer (bit index) room grids are added on (default 0). Returns this. */
    public RoomRunner collisionLayer(int layer) {
        this.collisionLayer = layer;
        return this;
    }

    /**
     * Enters a room at a local position: at once if its map is ready, otherwise as soon as its group has loaded
     * ({@link #busy()} meanwhile).
     *
     * @throws TileMapException if the world has no such room
     */
    public void enter(String roomName, float localX, float localY) {
        WorldRoom target = map.room(roomName);
        if (target == null) {
            throw new TileMapException(map.source(), "no room named \"" + roomName + "\"");
        }
        begin(target, localX, localY, null, RoomTransition.CUT);
    }

    /** Advances transitions and checks the room edges; call every frame with the unscaled delta. */
    public void update(float unscaledDelta) {
        switch (phase) {
            case NONE -> {
                checkPickups();
                checkEdges();
            }
            case LOADING -> {
                if (ready(pendingRoom)) {
                    perform();
                }
            }
            case FADE_OUT -> {
                t += unscaledDelta;
                cover = fadeSeconds <= 0f ? 1f : Math.min(1f, t / fadeSeconds);
                if (cover >= 1f && ready(pendingRoom)) {
                    swap(false);
                    phase = Phase.FADE_IN;
                    t = 0f;
                }
            }
            case FADE_IN -> {
                t += unscaledDelta;
                cover = fadeSeconds <= 0f ? 0f : Math.max(0f, 1f - t / fadeSeconds);
                if (cover <= 0f) {
                    finish();
                }
            }
            case SCROLL -> {
                t += unscaledDelta;
                float a = scrollSeconds <= 0f ? 1f : Math.min(1f, t / scrollSeconds);
                float s = a * a * (3f - 2f * a);
                rig.position.set(camFrom).lerp(camTo, s);
                if (a >= 1f) {
                    endScroll();
                    finish();
                }
            }
        }
    }

    /**
     * Takes the door the player's position is in, if any.
     *
     * @return false if the player is in no door or a transition is running
     */
    public boolean useDoor() {
        if (phase != Phase.NONE || room == null) {
            return false;
        }
        Vector2 p = world.get(player, Transform.class).position;
        for (int i = 0; i < doors.size(); i++) {
            WorldDoor door = doors.get(i);
            if (door.area().contains(p)) {
                if (gates != null) {
                    RoomGating.DoorLock lock = gating(room, tiles).doors.get(i);
                    String id = "door " + room.name() + "/" + (door.name() != null ? door.name() : String.valueOf(i));
                    if (!gates.pass(id, lock.requires(), lock.consumes())) {
                        listener.exitBlocked(new ExitBlocked(lock.requires(), gates.missing(lock.requires()),
                                door.target()));
                        return false;
                    }
                }
                begin(map.room(door.target()), 0f, 0f, door, RoomTransition.parse(door.transition()));
                return true;
            }
        }
        return false;
    }

    /** The door the player's position is in, or null (for prompts such as "Up: enter"). */
    public WorldDoor doorAtPlayer() {
        if (room == null) {
            return null;
        }
        Vector2 p = world.get(player, Transform.class).position;
        for (WorldDoor door : doors) {
            if (door.area().contains(p)) {
                return door;
            }
        }
        return null;
    }

    /** Whether a transition (or the first room's loading) is running. */
    public boolean busy() {
        return phase != Phase.NONE;
    }

    /** The fade cover's opacity, 0 to 1; draw a full-screen rectangle with it over the game. */
    public float cover() {
        return cover;
    }

    /** The current room, or null before the first one is entered. */
    public WorldRoom room() {
        return room;
    }

    /** The current room's map, or null. */
    public TileMap map() {
        return tiles;
    }

    /** The world being played. */
    public MapWorld world() {
        return map;
    }

    /** The doors of the current room. */
    public List<WorldDoor> doors() {
        return doors;
    }

    /** Entities spawned from the current room (destroyed when it is left, unless persistent). */
    public IntArray spawned() {
        return spawned;
    }

    /** Visited rooms, the current room and the player's current local position. */
    public WorldProgress progress() {
        if (room != null && phase == Phase.NONE && world.isAlive(player)) {
            Vector2 p = world.get(player, Transform.class).position;
            progress.set(room.name(), p.x, p.y);
        }
        return progress;
    }

    /** Restores visited rooms from a save (call before {@link #enter}). */
    public void restore(WorldProgress saved) {
        for (String name : saved.visited()) {
            progress.visit(name);
        }
    }

    /** Leaves the current room and unloads every group the runner loaded (scene exit). */
    public void dispose() {
        if (oldTiles != null) {
            endScroll();
        }
        if (room != null) {
            leave(true);
            room = null;
            tiles = null;
        }
        if (phase != Phase.NONE) {
            time.setPaused(wasPaused);
            phase = Phase.NONE;
        }
        cover = 0f;
        if (manageGroups) {
            for (String group : groups.keys()) {
                assets.unloadGroup(group);
            }
        }
        groups.clear();
    }

    // ---- transitions ----

    private void checkEdges() {
        if (room == null || !world.isAlive(player)) {
            return;
        }
        Vector2 p = world.get(player, Transform.class).position;
        WorldExit exit = null;
        if (p.x > room.width()) {
            exit = map.exitAt(room, WorldExit.Side.RIGHT, p.y);
        } else if (p.x < 0f) {
            exit = map.exitAt(room, WorldExit.Side.LEFT, p.y);
        } else if (p.y > room.height()) {
            exit = map.exitAt(room, WorldExit.Side.UP, p.x);
        } else if (p.y < 0f) {
            exit = map.exitAt(room, WorldExit.Side.DOWN, p.x);
        }
        if (exit == null) {
            blockedLock = null;
            return;
        }
        if (gates != null && !passEdge(exit, p)) {
            return;
        }
        blockedLock = null;
        map.toWorld(room, p.x, p.y, tmp);
        map.toLocal(exit.to(), tmp.x, tmp.y, tmp);
        begin(exit.to(), tmp.x, tmp.y, null, RoomTransition.SCROLL);
    }

    // ---- gating (F-080) ----

    private RoomGating gating(WorldRoom r, TileMap m) {
        RoomGating g = gating.get(r.name());
        if (g == null) {
            g = new RoomGating(r, m);
            gating.put(r.name(), g);
        }
        return g;
    }

    /** Whether the player may cross an edge exit; if not, holds them inside the room (and tells the game once). */
    private boolean passEdge(WorldExit exit, Vector2 p) {
        WorldRoom target = exit.to();
        if (!gating.containsKey(target.name()) && !ready(target)) {
            hold(exit, p);   // the neighbour's map (and its gates) is still loading
            return false;
        }
        float[] seg = segment(exit);
        StringBuilder requires = new StringBuilder();
        boolean consumes = true;
        for (WorldRoom r : List.of(room, target)) {
            RoomGating g = r == room ? gating(room, tiles) : gating(r, gating.containsKey(r.name()) ? null : maps.map(r));
            for (RoomGating.Gate gate : g.gates) {
                if (touches(r, gate.area(), seg, tiles.tileWidth(), tiles.tileHeight())) {
                    if (requires.length() > 0) {
                        requires.append(',');
                    }
                    requires.append(gate.requires());
                    consumes &= gate.consumes();
                }
            }
        }
        String id = edgeId(exit, seg);
        if (gates.pass(id, requires.toString(), consumes)) {
            return true;
        }
        hold(exit, p);
        if (!id.equals(blockedLock)) {
            blockedLock = id;
            listener.exitBlocked(new ExitBlocked(requires.toString(), gates.missing(requires.toString()),
                    target.name()));
        }
        return false;
    }

    private void hold(WorldExit exit, Vector2 p) {
        float e = 0.001f;
        float x = Math.max(e, Math.min(room.width() - e, p.x));
        float y = Math.max(e, Math.min(room.height() - e, p.y));
        world.get(player, Transform.class).teleport(x, y);
    }

    /** An edge exit as a world segment: x0, y0, x1, y1. */
    private static float[] segment(WorldExit e) {
        WorldRoom r = e.from();
        return switch (e.side()) {
            case LEFT -> new float[] {r.x(), r.y() + e.start(), r.x(), r.y() + e.end()};
            case RIGHT -> new float[] {r.x() + r.width(), r.y() + e.start(), r.x() + r.width(), r.y() + e.end()};
            case DOWN -> new float[] {r.x() + e.start(), r.y(), r.x() + e.end(), r.y()};
            case UP -> new float[] {r.x() + e.start(), r.y() + r.height(), r.x() + e.end(), r.y() + r.height()};
        };
    }

    /** Whether a gate (local area of room r) lies within a tile of the segment and overlaps its stretch. */
    private static boolean touches(WorldRoom r, Rectangle a, float[] seg, float tw, float th) {
        float x0 = r.x() + a.x;
        float y0 = r.y() + a.y;
        float x1 = x0 + a.width;
        float y1 = y0 + a.height;
        boolean near = x1 >= seg[0] - tw && x0 <= seg[2] + tw && y1 >= seg[1] - th && y0 <= seg[3] + th;
        boolean overlaps = seg[0] == seg[2] ? y1 > seg[1] && y0 < seg[3] : x1 > seg[0] && x0 < seg[2];
        return near && overlaps;
    }

    /** The same ID from both sides of an edge (as the progression check's). */
    private static String edgeId(WorldExit e, float[] s) {
        String a = e.from().name();
        String b = e.to().name();
        return "edge " + (a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a) + " " + Math.round(s[0] * 100f) + ","
                + Math.round(s[1] * 100f) + "," + Math.round(s[2] * 100f) + "," + Math.round(s[3] * 100f);
    }

    /** Takes the pickup the player stands in, if any. */
    private void checkPickups() {
        if (gates == null || room == null || !world.isAlive(player)) {
            return;
        }
        Vector2 p = world.get(player, Transform.class).position;
        for (RoomGating.Pickup pickup : gating(room, tiles).pickups) {
            if (!pickup.area().contains(p) || gates.taken(room.name(), pickup.label())) {
                continue;
            }
            gates.grant(pickup.grants());
            gates.take(room.name(), pickup.label());
            for (int i = spawned.size - 1; i >= 0; i--) {
                int e = spawned.get(i);
                if (e != player && world.isAlive(e) && world.has(e, Transform.class)
                        && pickup.area().contains(world.get(e, Transform.class).position)) {
                    world.destroy(e);
                    spawned.removeIndex(i);
                }
            }
            LOG.info("took " + pickup.grants() + " in room " + room.name());
            listener.granted(new Granted(pickup.grants(), room.name(), pickup.label()));
        }
    }

    private void begin(WorldRoom target, float x, float y, WorldDoor door, RoomTransition how) {
        pendingRoom = target;
        pendingX = x;
        pendingY = y;
        pendingDoor = door;
        pendingHow = how;
        wasPaused = time.paused();
        time.setPaused(true);
        t = 0f;
        request(target);
        if (how == RoomTransition.FADE) {
            phase = Phase.FADE_OUT;
            cover = 0f;
        } else if (ready(target)) {
            perform();
        } else {
            phase = Phase.LOADING;
        }
    }

    private void perform() {
        if (pendingHow == RoomTransition.SCROLL && rig != null && room != null) {
            startScroll();
        } else {
            swap(false);
            finish();
        }
    }

    private void startScroll() {
        WorldRoom from = room;
        Vector2 cam = rig.position;
        float camWorldX = from.x() + cam.x;
        float camWorldY = from.y() + cam.y;
        swap(true);
        float dx = from.x() - room.x();
        float dy = from.y() - room.y();
        shift(oldTiles, dx, dy);
        camFrom.set(camWorldX - room.x(), camWorldY - room.y());
        Vector2 p = world.get(player, Transform.class).position;
        camTo.set(clampView(p.x, rig.viewWidth(), room.width()), clampView(p.y, rig.viewHeight(), room.height()));
        if (follow != null) {
            followTarget = follow.target;
            follow.target = null;
        }
        rig.position.set(camFrom);
        phase = Phase.SCROLL;
        t = 0f;
    }

    private void endScroll() {
        if (oldTiles != null) {
            unshift(oldTiles);
            listener.roomLeft(oldRoom, oldTiles);
        }
        oldTiles = null;
        oldRoom = null;
        if (follow != null && followTarget != null) {
            follow.target = followTarget;
            followTarget = null;
        }
    }

    private void finish() {
        phase = Phase.NONE;
        cover = 0f;
        time.setPaused(wasPaused);
    }

    /** Leaves the current room (if any) and enters the pending one. */
    private void swap(boolean keepOldMap) {
        WorldRoom target = pendingRoom;
        if (room != null) {
            leave(!keepOldMap);
            if (keepOldMap) {
                oldRoom = room;
                oldTiles = tiles;
            }
        }
        TileMap next = maps.map(target);
        float x = pendingX;
        float y = pendingY;
        if (pendingDoor != null) {
            Vector2 arrive = arrival(target, next, pendingDoor, tmp);
            x = arrive.x;
            y = arrive.y;
        }
        room = target;
        tiles = next;
        grid = next.collision();
        collision.addTileGrid(grid, collisionLayer);
        if (gates != null) {
            gating(target, next);
            RoomGating.removeTaken(next, gates, target.name());
        }
        IntArray made = spawner.spawn(world, next);
        spawned.clear();
        spawned.addAll(made);
        doors = MapWorld.doors(target, next);
        for (WorldDoor door : doors) {
            String where = "door \"" + door.name() + "\" in room \"" + target.name() + "\"";
            if (map.room(door.target()) == null) {
                throw new TileMapException(next.source(), where + ": no room named \"" + door.target() + "\"");
            }
            if (RoomTransition.parse(door.transition()) == null) {
                throw new TileMapException(next.source(), where + ": unknown transition \"" + door.transition()
                        + "\" (scroll, fade or cut)");
            }
        }
        if (world.isAlive(player)) {
            world.get(player, Transform.class).teleport(x, y);
        }
        progress.visit(target.name());
        progress.set(target.name(), x, y);
        if (follow != null) {
            bounds.set(0f, 0f, target.width(), target.height());
            follow.bounds = bounds;
        }
        if (rig != null && pendingHow != RoomTransition.SCROLL) {
            rig.position.set(clampView(x, rig.viewWidth(), target.width()),
                    clampView(y, rig.viewHeight(), target.height()));
        }
        listener.roomEntered(target, next);
        LOG.debug("entered room " + target.name());
        preload();
    }

    private void leave(boolean notify) {
        for (int i = 0; i < spawned.size; i++) {
            int e = spawned.get(i);
            if (e != player && world.isAlive(e) && !world.hasTag(e, PERSISTENT)) {
                world.destroy(e);
            }
        }
        spawned.clear();
        if (grid != null) {
            collision.removeTileGrid(grid);
            grid = null;
        }
        if (notify) {
            listener.roomLeft(room, tiles);
        }
    }

    /** Where a door puts the player: the target map's object named by {@code to}, else "arrive", else its centre. */
    private static Vector2 arrival(WorldRoom target, TileMap next, WorldDoor door, Vector2 out) {
        String name = door.arrive() != null ? door.arrive() : "arrive";
        if (find(next, name, out)) {
            return out;
        }
        if (door.arrive() != null) {
            throw new TileMapException(next.source(), "door \"" + door.name() + "\" leads to \"" + door.arrive()
                    + "\" in room \"" + target.name() + "\", which has no object of that name");
        }
        return out.set(target.width() / 2f, target.height() / 2f);
    }

    /** A named object's arrival point: the bottom centre of a rectangle, the point itself for a point object. */
    static boolean find(TileMap map, String name, Vector2 out) {
        float unit = map.tileWidth() / map.tiled().getProperties().get("tilewidth", 1, Integer.class);
        return find(map.tiled().getLayers(), name, unit, out);
    }

    private static boolean find(MapLayers layers, String name, float unit, Vector2 out) {
        for (MapLayer layer : layers) {
            if (layer instanceof com.badlogic.gdx.maps.MapGroupLayer group) {
                if (find(group.getLayers(), name, unit, out)) {
                    return true;
                }
                continue;
            }
            for (MapObject o : layer.getObjects()) {
                if (!name.equals(o.getName())) {
                    continue;
                }
                if (o instanceof RectangleMapObject r && r.getRectangle().width > 0f) {
                    Rectangle px = r.getRectangle();
                    out.set((px.x + px.width / 2f) * unit, px.y * unit);
                } else {
                    MapProperties p = o.getProperties();
                    out.set(p.get("x", 0f, Float.class) * unit, p.get("y", 0f, Float.class) * unit);
                }
                return true;
            }
        }
        return false;
    }

    // ---- groups ----

    private void request(WorldRoom r) {
        if (!manageGroups || r == null || groups.containsKey(r.mapId())) {
            return;
        }
        groups.put(r.mapId(), assets.loadGroup(r.mapId()));
    }

    private boolean ready(WorldRoom r) {
        if (!manageGroups) {
            return true;
        }
        request(r);
        AsyncLoad load = groups.get(r.mapId());
        return load == null || load.isDone();
    }

    /** Requests the current room's neighbours and door targets; unloads the groups of every other room. */
    private void preload() {
        if (!manageGroups) {
            return;
        }
        ObjectMap<String, Boolean> wanted = new ObjectMap<>();
        wanted.put(room.mapId(), Boolean.TRUE);
        if (oldRoom != null) {
            wanted.put(oldRoom.mapId(), Boolean.TRUE);
        }
        for (WorldRoom n : map.neighbours(room)) {
            wanted.put(n.mapId(), Boolean.TRUE);
            request(n);
        }
        for (WorldDoor d : doors) {
            WorldRoom target = map.room(d.target());
            wanted.put(target.mapId(), Boolean.TRUE);
            request(target);
        }
        for (ObjectMap.Entries<String, AsyncLoad> it = groups.entries(); it.hasNext();) {
            ObjectMap.Entry<String, AsyncLoad> e = it.next();
            if (!wanted.containsKey(e.key)) {
                assets.unloadGroup(e.key);
                it.remove();
            }
        }
    }

    /** The groups the runner has requested and not unloaded (tests, debug lines). */
    public java.util.Set<String> loadedGroups() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (String g : groups.keys()) {
            out.add(g);
        }
        return out;
    }

    // ---- helpers ----

    /** Shifts a map's top-level layers by a distance in world units (y up) so it draws beside the new room. */
    private void shift(TileMap m, float dx, float dy) {
        float px = m.tiled().getProperties().get("tilewidth", 1, Integer.class) / m.tileWidth();
        MapLayers layers = m.tiled().getLayers();
        oldOffsets = new float[layers.size() * 2];
        for (int i = 0; i < layers.size(); i++) {
            MapLayer l = layers.get(i);
            oldOffsets[i * 2] = l.getOffsetX();
            oldOffsets[i * 2 + 1] = l.getOffsetY();
            l.setOffsetX(l.getOffsetX() + dx * px);
            l.setOffsetY(l.getOffsetY() - dy * px);   // Tiled offsets grow downwards
            l.invalidateRenderOffset();
        }
    }

    private void unshift(TileMap m) {
        MapLayers layers = m.tiled().getLayers();
        for (int i = 0; i < layers.size() && oldOffsets != null && i * 2 + 1 < oldOffsets.length; i++) {
            MapLayer l = layers.get(i);
            l.setOffsetX(oldOffsets[i * 2]);
            l.setOffsetY(oldOffsets[i * 2 + 1]);
            l.invalidateRenderOffset();
        }
        oldOffsets = null;
    }

    /** The camera centre on one axis that keeps a view of {@code view} inside {@code [0, size]}. */
    static float clampView(float target, float view, float size) {
        if (view <= 0f) {
            return target;
        }
        if (view >= size) {
            return size / 2f;
        }
        return MathUtils.clamp(target, view / 2f, size - view / 2f);
    }
}
