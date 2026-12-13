package dev.ember2d.kit.procgen.rooms;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.util.ArrayList;
import java.util.List;

/**
 * Stitching prebuilt rooms (F-040):
 * <ul>
 *   <li>{@code rooms_graph} (top-down, roguelike): {@code {"step": "rooms_graph", "rooms": "rooms/dungeon",
 *       "count": 8, "branches": 3, "special": ["treasure", "shop"], "corridor": [1, 4], "loops": 0.2}}: a main path
 *       of {@code count} rooms from a {@code start} room to an {@code exit} room, {@code branches} side rooms (the
 *       {@code special} tags first; other path and branch rooms are the set's untagged ones), placed by matching
 *       connectors (opposite sides, same width) with a straight
 *       corridor {@code corridor} cells long between them, without overlap, picking among every fitting option by
 *       room weight and the space left to grow on;
 *       {@code loops}: the chance to join two rooms whose free connectors face each other;</li>
 *   <li>{@code rooms_grid} (platformers, side on): {@code {"step": "rooms_grid", "rooms": "rooms/cave",
 *       "slots": [4, 4]}}: equal-sized rooms in slots; a path from the top row to the bottom row; path rooms have
 *       the openings the path needs (left, right, up, down), the others any; chance cells become wall or floor;</li>
 *   <li>{@code rooms_chain} (runners, linear stages): {@code {"step": "rooms_chain", "rooms": "rooms/run",
 *       "count": 6}}: segments left to right, each one's left connector at the height of the last one's right
 *       connector; segments above the game's difficulty are left out.</li>
 * </ul>
 * Rooms keep their tiles (layer by layer), objects and tags (as regions); unused connectors are walled up
 * ({@code wallTile} on {@code wallLayer}); corridors are floor ({@code floorTile} on {@code floorLayer}) with walls
 * beside them. Marks {@code start} and {@code exit} go to the start and exit rooms; the {@link RoomGraph} is shared as
 * {@code "rooms"}.
 *
 * <p>F-077, room-based levels:
 * <ul>
 *   <li><b>Seamless terrain:</b> {@code "terrain": {"layer": "terrain", "table": "tiles/dungeon_walls"}} (a bitmask
 *       table; {@code "kind"}: the cell kind of its terrain, default the table's {@code terrain}) or
 *       {@code "terrain": {"layer": "terrain", "tileset": "tiles.dungeon.tsx", "wangSet": "walls",
 *       "terrains": {"wall": "rock"}}} (a Wang set; {@code terrains} maps cell kinds to colours, default each colour
 *       to the kind of the same name); {@code firstgid} (default 1) and {@code properties} as in {@code paint}. The
 *       rooms' tile layer of that name is read as cell kinds instead of pasted; after the rooms, corridors and walls,
 *       the whole level is painted with the table or Wang set on that layer, so seams and corridors autotile.</li>
 *   <li><b>Markers:</b> room objects on the layer {@code markers} go to the level's {@code markers} layer with the
 *       property {@code room} (the room's map ID); {@code place} rules can use them ({@code "at": "marker:poi"}).</li>
 *   <li><b>Generated rooms:</b> room set entries {@code {"graph": ..., "count": n}} (see {@link RoomSet}), or the
 *       same objects in a {@code rooms} list: {@code "rooms": ["rooms/dungeon", {"graph": "levelgen/cave_room",
 *       "count": 2}]}.</li>
 *   <li><b>Tilesets:</b> every room map's tilesets must be the level's tile source map's (same name, first global
 *       id and image), so a level can use several tilesets; a mismatch is a data error naming both.</li>
 * </ul>
 */
@PublicApi
public final class RoomSteps {

    private RoomSteps() {
    }

    public static void register(StepRegistry r) {
        r.step("rooms_graph", GraphStitch::new);
        r.step("rooms_grid", GridStitch::new);
        r.step("rooms_chain", ChainStitch::new);
    }

    /** Room sets by asset ID, read again after a hot reload; generated rooms and the terrain painter (F-077). */
    abstract static class RoomStep implements Step {
        private final ObjectMap<String, RoomSet> sets = new ObjectMap<>();
        private final ObjectMap<String, Terrain> terrains = new ObjectMap<>();
        private int generation = Integer.MIN_VALUE;
        private LevelGenerator roomGraphs;
        /** The level's terrain, set by {@link #set} for this run (null without a {@code terrain} parameter). */
        Terrain terrain;

        /** The rooms for this level: the sets' rooms and, made now, the generated ones. */
        RoomSet set(GenContext c) {
            Assets assets = c.assets();
            if (assets.generation() != generation) {
                generation = assets.generation();
                sets.clear();
                terrains.clear();
                roomGraphs = null;
            }
            terrain = terrain(c);
            JsonValue rooms = c.params().get("rooms");
            List<String> ids = new ArrayList<>();
            List<RoomSet.Generated> generated = new ArrayList<>();
            if (rooms != null && rooms.isArray()) {
                for (JsonValue e = rooms.child; e != null; e = e.next) {
                    if (e.isString()) {
                        ids.add(e.asString());
                    } else {
                        generated.add(new RoomSet.Generated(e.getString("graph"), e.getInt("count", 1),
                                e.has("tags") ? List.of(e.get("tags").asStringArray()) : null,
                                e.has("weight") ? e.getFloat("weight") : null, e.has("min") ? e.getInt("min") : null,
                                e.has("max") ? e.getInt("max") : null,
                                e.has("difficulty") ? e.getFloat("difficulty") : null));
                    }
                }
            } else {
                ids.add(c.params().getString("rooms"));
            }
            List<Room> all = new ArrayList<>();
            RoomSet only = null;
            for (String id : ids) {
                RoomSet set = sets.get(id);
                if (set == null) {
                    set = RoomSet.load(assets, id);
                    checkTilesets(c, set.rooms(), assets.path(id));
                    sets.put(id, set);
                }
                only = set;
                all.addAll(set.rooms());
                generated.addAll(set.generated());
            }
            if (ids.size() == 1 && generated.isEmpty()) {
                return only;   // no generated rooms: the set as it was (F-040)
            }
            ObjectMap<String, Integer> next = new ObjectMap<>();
            for (RoomSet.Generated g : generated) {
                for (int i = 0; i < g.count(); i++) {
                    int k = next.get(g.graph(), 0);
                    next.put(g.graph(), k + 1);
                    all.add(generate(c, g, k));
                }
            }
            return RoomSet.of(String.join("+", ids), all);
        }

        /** Runs a room graph for the k-th generated room of a level, with a seed taken from the level's. */
        private Room generate(GenContext c, RoomSet.Generated g, int k) {
            if (roomGraphs == null) {
                roomGraphs = new LevelGenerator(c.assets(), c.steps());
            }
            long seed = c.rng().nextLong();
            dev.ember2d.kit.procgen.graph.LevelGraph graph = roomGraphs.graph(g.graph());
            GeneratedLevel level;
            try {
                level = roomGraphs.generate(g.graph(), seed, c.gen());
            } catch (LevelGenerationException e) {
                throw c.fail("the room graph \"" + g.graph() + "\" made no room: " + e.getMessage());
            }
            String id = "gen:" + g.graph() + "/" + k;
            List<String> problems = new ArrayList<>();
            Room room = Room.fromLevel(level.grid(), level.kinds(), level.layers(), level.objects(), graph.room(), id,
                    problems);
            if (!problems.isEmpty()) {
                throw new ProcgenDataException(c.assets().path(g.graph()), problems);
            }
            if (level.tilesId() != null && c.tiles() != null && !level.tilesId().equals(c.tiles())) {
                com.badlogic.gdx.maps.tiled.TiledMap theirs = c.assets().get(level.tilesId(),
                        com.badlogic.gdx.maps.tiled.TiledMap.class);
                for (com.badlogic.gdx.maps.tiled.TiledMapTileSet set : theirs.getTileSets()) {
                    room.tilesets.add(new Room.TilesetRef(set.getName(),
                            set.getProperties().get("firstgid", 1, Integer.class),
                            set.getProperties().get("imagesource", String.class)));
                }
                checkTilesets(c, List.of(room), c.assets().path(g.graph()));
            }
            g.apply(room);
            return room;
        }

        /** Every room tileset must be one of the level's tile source map's: same name, first global id and image. */
        static void checkTilesets(GenContext c, List<Room> rooms, String file) {
            if (c.tiles() == null || !c.assets().contains(c.tiles())) {
                return;
            }
            List<Room.TilesetRef> source = new ArrayList<>();
            for (com.badlogic.gdx.maps.tiled.TiledMapTileSet set : c.assets().get(c.tiles(),
                    com.badlogic.gdx.maps.tiled.TiledMap.class).getTileSets()) {
                source.add(new Room.TilesetRef(set.getName(), set.getProperties().get("firstgid", 1, Integer.class),
                        set.getProperties().get("imagesource", String.class)));
            }
            List<String> problems = new ArrayList<>();
            for (Room r : rooms) {
                for (Room.TilesetRef t : r.tilesets) {
                    if (!source.contains(t)) {
                        problems.add(r.id + ": tileset " + describe(t) + " is not one of the tile source "
                                + c.tiles() + "'s: " + describeAll(source));
                    }
                }
            }
            if (!problems.isEmpty()) {
                throw new ProcgenDataException(file, problems);
            }
        }

        private static String describe(Room.TilesetRef t) {
            return "\"" + t.name() + "\" (first GID " + t.firstGid() + ", image " + t.image() + ")";
        }

        private static String describeAll(List<Room.TilesetRef> list) {
            List<String> out = new ArrayList<>();
            for (Room.TilesetRef t : list) {
                out.add(describe(t));
            }
            return String.join(", ", out);
        }

        /** The {@code terrain} parameter's painter and kinds, or null without one. */
        private Terrain terrain(GenContext c) {
            JsonValue t = c.params().get("terrain");
            if (t == null) {
                return null;
            }
            String key = t.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.minimal);
            Terrain cached = terrains.get(key);
            if (cached == null) {
                cached = Terrain.of(c, t);
                terrains.put(key, cached);
            }
            return cached;
        }

        /** After stitching: paints the whole level's terrain cells in one pass (F-077). */
        void finishTerrain(GenContext c) {
            if (terrain != null) {
                terrain.paint(c);
            }
        }

        @Override
        public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
            JsonValue rooms = p.get("rooms");
            if (rooms == null || !(rooms.isString() || rooms.isArray() && rooms.size > 0)) {
                problems.add("needs \"rooms\": a room set asset ID (or a list of set IDs and {\"graph\": ..., "
                        + "\"count\": n} entries)");
            } else if (rooms.isArray()) {
                for (JsonValue e = rooms.child; e != null; e = e.next) {
                    if (!e.isString() && (!e.isObject() || e.getString("graph", null) == null)) {
                        problems.add("rooms: each entry is a room set ID or {\"graph\": room graph ID, \"count\": n}");
                    }
                }
            }
            kinds.id(p.getString("floor", "floor"));
            kinds.id(p.getString("wall", "wall"));
            JsonValue t = p.get("terrain");
            if (t != null) {
                if (!t.isObject()) {
                    problems.add("terrain: {\"layer\": ..., \"table\": ...} or {\"layer\": ..., \"tileset\": ..., "
                            + "\"wangSet\": ...}");
                } else if (t.has("table") == (t.has("tileset") || t.has("wangSet"))
                        || t.has("tileset") != t.has("wangSet")) {
                    problems.add("terrain: needs either \"table\" (a bitmask table) or \"tileset\" and \"wangSet\"");
                } else {
                    if (t.has("kind") && !kinds.has(t.getString("kind"))) {
                        problems.add("terrain.kind: unknown cell kind; kinds: " + kinds.names());
                    }
                    JsonValue map = t.get("terrains");
                    for (JsonValue e = map == null ? null : map.child; e != null; e = e.next) {
                        if (!kinds.has(e.name)) {
                            problems.add("terrain.terrains." + e.name + ": unknown cell kind; kinds: " + kinds.names());
                        }
                    }
                }
            }
        }
    }

    /** A {@code terrain} parameter: the painter, its layer and which cell kind each of its terrains is (F-077). */
    static final class Terrain {
        final String layer;
        final TerrainPainter painter;
        final String source;
        final int firstgid;
        /** Terrain number (1..) to cell kind id, -1 for none. */
        final int[] kindOfTerrain;
        /** Cell kind id to terrain number (0: not painted). */
        final int[] terrainOfKind;
        final JsonValue properties;

        private Terrain(String layer, TerrainPainter painter, String source, int firstgid, int[] kindOfTerrain,
                int[] terrainOfKind, JsonValue properties) {
            this.layer = layer;
            this.painter = painter;
            this.source = source;
            this.firstgid = firstgid;
            this.kindOfTerrain = kindOfTerrain;
            this.terrainOfKind = terrainOfKind;
            this.properties = properties;
        }

        static Terrain of(GenContext c, JsonValue t) {
            Assets assets = c.assets();
            TerrainPainter painter;
            String source;
            String[] names;
            if (t.has("table")) {
                String id = t.getString("table");
                if (!assets.contains(id)) {
                    throw new IllegalArgumentException(c.stepName() + ": the manifest has no JSON asset \"" + id
                            + "\" (a bitmask table)");
                }
                source = assets.path(id);
                painter = TerrainPainter.fromBitmaskTable(assets.get(id, JsonValue.class), source);
                names = new String[] {t.getString("kind", painter.terrains()[0])};
            } else {
                String id = t.getString("tileset");
                if (!assets.contains(id)) {
                    throw new IllegalArgumentException(c.stepName() + ": the manifest has no text asset \"" + id
                            + "\" (the tileset's TSX)");
                }
                source = assets.path(id);
                painter = TerrainPainter.fromWangSet(assets.get(id, String.class), t.getString("wangSet"), source);
                String[] colours = painter.terrains();
                names = new String[colours.length];
                JsonValue map = t.get("terrains");
                for (int i = 0; i < colours.length; i++) {
                    if (map == null) {
                        names[i] = c.kinds().has(colours[i]) ? colours[i] : null;
                    }
                }
                for (JsonValue e = map == null ? null : map.child; e != null; e = e.next) {
                    int n = painter.terrain(e.asString());
                    if (n == 0) {
                        throw new IllegalArgumentException(c.stepName() + ": the Wang set has no colour \""
                                + e.asString() + "\"; colours: " + java.util.Arrays.toString(colours));
                    }
                    names[n - 1] = e.name;
                }
            }
            int[] kindOfTerrain = new int[names.length + 1];
            int[] terrainOfKind = new int[c.kinds().size()];
            kindOfTerrain[0] = -1;
            for (int i = 0; i < names.length; i++) {
                kindOfTerrain[i + 1] = names[i] == null ? -1 : c.kinds().id(names[i]);
                if (names[i] != null) {
                    terrainOfKind[kindOfTerrain[i + 1]] = i + 1;
                }
            }
            return new Terrain(t.getString("layer", "terrain"), painter, source, t.getInt("firstgid", 1),
                    kindOfTerrain, terrainOfKind, t.get("properties"));
        }

        /** The cell kind a room's terrain tile stands for. */
        int kindOf(Room room, int x, int y, int gid) {
            int t = painter.terrainOfTile(gid - firstgid);
            int kind = t > 0 && t < kindOfTerrain.length ? kindOfTerrain[t] : -1;
            if (kind < 0) {
                throw new ProcgenDataException(room.id, List.of("terrain cell " + x + "," + y + ": tile " + gid
                        + (t > 0 ? " is terrain \"" + painter.terrains()[t - 1] + "\", which is no cell kind"
                                : " is not one of " + source + "'s terrain tiles (first GID " + firstgid + ")")));
            }
            return kind;
        }

        /** Paints every cell of a terrain kind on the layer, over the whole level. */
        void paint(GenContext c) {
            IntGrid g = c.grid();
            int[] cells = g.cells();
            int[] terrain = new int[cells.length];
            for (int i = 0; i < cells.length; i++) {
                int k = cells[i];
                terrain[i] = k >= 0 && k < terrainOfKind.length ? terrainOfKind[k] : 0;
            }
            int[] out = new int[cells.length];
            painter.paint(terrain, g.width(), g.height(), firstgid, out, c.rng());
            TileLayers.Layer l = c.layers().layer(layer);
            for (JsonValue e = properties == null ? null : properties.child; e != null; e = e.next) {
                l.properties.put(e.name, e.asString());
            }
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    l.set(x, y, out[y * g.width() + x]);
                }
            }
        }
    }

    // ---- shared helpers -----------------------------------------------------------------------------

    /**
     * Copies a room into the level at (ox, oy): cells, tiles, objects, tag regions. With a terrain (F-077), the room's
     * terrain layer gives cell kinds and is not pasted (the terrain pass paints it).
     */
    static void stamp(GenContext c, Room room, int ox, int oy, int floor, int wall, RandomXS rng, Terrain terrain) {
        IntGrid g = c.grid();
        int ti = terrain == null ? -1 : room.layerNames.indexOf(terrain.layer, false);
        int[] terrainGids = ti < 0 ? null : room.layerGids.get(ti);
        for (int y = 0; y < room.height; y++) {
            for (int x = 0; x < room.width; x++) {
                int i = y * room.width + x;
                if (terrainGids != null && terrainGids[i] != 0) {
                    g.set(ox + x, oy + y, terrain.kindOf(room, x, y, terrainGids[i]));
                    continue;
                }
                switch (room.cells[i]) {
                    case Room.FLOOR -> g.set(ox + x, oy + y, floor);
                    case Room.WALL -> g.set(ox + x, oy + y, wall);
                    case Room.CHANCE -> g.set(ox + x, oy + y, rng.chance(room.chance[i]) ? wall : floor);
                    default -> { }
                }
            }
        }
        for (int l = 0; l < room.layerNames.size; l++) {
            TileLayers.Layer layer = c.layers().layer(room.layerNames.get(l));
            layer.properties.putAll(room.layerProps.get(l));
            if (l == ti) {
                continue;   // F-077: painted over the whole level after stitching
            }
            int[] gids = room.layerGids.get(l);
            for (int y = 0; y < room.height; y++) {
                for (int x = 0; x < room.width; x++) {
                    int gid = gids[y * room.width + x];
                    if (gid != 0 && g.inside(ox + x, oy + y)) {
                        layer.set(ox + x, oy + y, gid);
                    }
                }
            }
        }
        for (Room.RoomObject o : room.objects) {
            PlacedObjects.PlacedObject p = c.objects().add(o.type, ox + o.x, oy + o.y);
            p.name = o.name;
            p.layer = o.layer;
            p.properties.putAll(o.properties);
            if (MapBuilder.MARKERS.equals(o.layer)) {
                p.properties.put("room", room.id);   // F-077
            }
        }
        g.region("room", ox, oy, room.width, room.height);
        for (String tag : room.tags) {
            g.region(tag, ox, oy, room.width, room.height);
        }
    }

    /** Paints one cell of floor or wall, with an optional tile. */
    static void cell(GenContext c, int x, int y, int kind, String layerParam, String tileParam) {
        c.grid().set(x, y, kind);
        int tile = c.params().getInt(tileParam, 0);
        if (tile != 0 && c.grid().inside(x, y)) {
            c.layers().layer(c.params().getString(layerParam, c.layers().all().size > 0
                    ? c.layers().all().first().name : "ground")).set(x, y, tile);
        }
    }

    /** Walls up a connector's cells. */
    static void close(GenContext c, RoomGraph.Node n, Room.Connector k, int wall) {
        for (int i = 0; i < k.width; i++) {
            int x = n.x + k.x + (k.side == Room.Side.UP || k.side == Room.Side.DOWN ? i : 0);
            int y = n.y + k.y + (k.side == Room.Side.LEFT || k.side == Room.Side.RIGHT ? i : 0);
            cell(c, x, y, wall, "wallLayer", "wallTile");
        }
    }

    /** The floor cell of a room nearest its middle (for marks). */
    static void markIn(GenContext c, String mark, RoomGraph.Node n, int floor) {
        int best = Integer.MAX_VALUE;
        int bx = n.centerX();
        int by = n.centerY();
        for (int y = n.y; y < n.y + n.room.height; y++) {
            for (int x = n.x; x < n.x + n.room.width; x++) {
                if (c.grid().get(x, y) != floor) {
                    continue;
                }
                int d = Math.abs(x - n.centerX()) + Math.abs(y - n.centerY());
                if (d < best) {
                    best = d;
                    bx = x;
                    by = y;
                }
            }
        }
        c.grid().mark(mark, bx, by);
    }

    /** A random room from candidates, by weight; null when there is none. */
    static Room pick(Array<Room> candidates, RandomXS rng) {
        float total = 0f;
        for (Room r : candidates) {
            total += r.weight;
        }
        if (candidates.size == 0 || total <= 0f) {
            return null;
        }
        float v = rng.nextFloat() * total;
        for (Room r : candidates) {
            v -= r.weight;
            if (v < 0f) {
                return r;
            }
        }
        return candidates.peek();
    }

    // ---- graph stitching ----------------------------------------------------------------------------

    static final class GraphStitch extends RoomStep {

        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            RoomSet set = set(c);
            RandomXS rng = c.rng();
            int floor = c.kind("floor", "floor");
            int wall = c.kind("wall", "wall");
            int count = Math.max(2, p.getInt("count", 8));
            int[] corridor = p.has("corridor") ? p.get("corridor").asIntArray() : new int[] {1, 4};
            RoomGraph graph = new RoomGraph();
            Array<int[]> corridors = new Array<>();   // x0, y0, x1, y1, width, horizontal
            IntGrid g = c.grid();

            Room startRoom = pick(withTag(set, graph, "start"), rng);
            if (startRoom == null) {
                throw c.fail("the room set has no room tagged \"start\"");
            }
            RoomGraph.Node start = new RoomGraph.Node(startRoom, (g.width() - startRoom.width) / 2,
                    (g.height() - startRoom.height) / 2);
            if (!fits(g, graph, start)) {
                throw c.fail("the start room does not fit the grid");
            }
            graph.nodes.add(start);
            graph.start = start;
            start.main = true;
            RoomGraph.Node last = start;
            for (int i = 1; i < count; i++) {
                String tag = i == count - 1 ? "exit" : null;
                RoomGraph.Node next = attach(c, set, graph, last, tag, corridor, corridors, rng);
                if (next == null) {
                    throw c.fail("main path stuck after " + i + " of " + count + " rooms");
                }
                next.main = true;
                last = next;
            }
            graph.exit = last;
            Array<String> special = new Array<>();
            if (p.has("special")) {
                special.addAll(p.get("special").asStringArray());
            }
            int branches = Math.max(p.getInt("branches", 2), special.size);
            for (int b = 0; b < branches; b++) {
                String tag = b < special.size ? special.get(b) : null;
                RoomGraph.Node placed = null;
                for (int tries = 0; tries < 12 && placed == null; tries++) {
                    RoomGraph.Node from = graph.nodes.get(rng.nextInt(graph.nodes.size()));
                    if (from != graph.exit) {
                        placed = attach(c, set, graph, from, tag, corridor, corridors, rng);
                    }
                }
                if (placed == null && tag != null) {
                    throw c.fail("no place for the \"" + tag + "\" room");
                }
            }
            loops(graph, p.getFloat("loops", 0f), corridor, corridors, rng);
            graph.depths();
            for (RoomGraph.Node n : graph.nodes) {
                stamp(c, n.room, n.x, n.y, floor, wall, rng, terrain);
            }
            for (int[] k : corridors) {
                dig(c, k, floor, wall);
            }
            for (RoomGraph.Node n : graph.nodes) {
                for (int k = 0; k < n.room.connectors.size; k++) {
                    if (!n.used[k]) {
                        close(c, n, n.room.connectors.get(k), wall);
                    }
                }
            }
            finishTerrain(c);
            markIn(c, "start", graph.start, floor);
            markIn(c, "exit", graph.exit, floor);
            c.share("rooms", graph);
        }

        private static Array<Room> withTag(RoomSet set, RoomGraph graph, String tag) {
            Array<Room> out = new Array<>();
            for (Room r : set.rooms()) {
                boolean ok = tag == null ? r.tags.isEmpty() : r.hasTag(tag);
                if (ok && placedCount(graph, r) < r.max) {
                    out.add(r);
                }
            }
            return out;
        }

        private static int placedCount(RoomGraph graph, Room r) {
            int n = 0;
            for (RoomGraph.Node node : graph.nodes) {
                if (node.room == r) {
                    n++;
                }
            }
            return n;
        }

        /** Places a room joined to a free connector of {@code from}; null when nothing fits. */
        private static RoomGraph.Node attach(GenContext c, RoomSet set, RoomGraph graph, RoomGraph.Node from,
                String tag, int[] corridor, Array<int[]> corridors, RandomXS rng) {
            Array<Room> candidates = withTag(set, graph, tag);
            if (tag != null && !"exit".equals(tag)) {
                for (int i = candidates.size - 1; i >= 0; i--) {
                    if (candidates.get(i).hasTag("start")) {
                        candidates.removeIndex(i);
                    }
                }
            }
            // every fitting option (a free connector, a room, its matching connector, a corridor length), then one
            // at random, by room weight and by how much space the new room leaves to grow on
            Array<RoomGraph.Node> options = new Array<>();
            com.badlogic.gdx.utils.FloatArray scores = new com.badlogic.gdx.utils.FloatArray();
            com.badlogic.gdx.utils.IntArray meta = new com.badlogic.gdx.utils.IntArray();   // k, j, gap
            IntGrid g = c.grid();
            for (int k = 0; k < from.room.connectors.size; k++) {
                if (from.used[k]) {
                    continue;
                }
                Room.Connector out = from.room.connectors.get(k);
                for (int r = 0; r < candidates.size; r++) {
                    Room room = candidates.get(r);
                    for (int j = 0; j < room.connectors.size; j++) {
                        Room.Connector in = room.connectors.get(j);
                        if (in.side != out.side.opposite() || in.width != out.width) {
                            continue;
                        }
                        int gap = rng.range(corridor[0], corridor[corridor.length - 1]);
                        int ax = from.x + out.x;
                        int ay = from.y + out.y;
                        int x;
                        int y;
                        switch (out.side) {
                            case RIGHT -> { x = ax + 1 + gap; y = ay - in.y; }
                            case LEFT -> { x = ax - gap - room.width; y = ay - in.y; }
                            case UP -> { x = ax - in.x; y = ay + 1 + gap; }
                            default -> { x = ax - in.x; y = ay - gap - room.height; }
                        }
                        RoomGraph.Node node = new RoomGraph.Node(room, x, y);
                        if (!fits(g, graph, node)) {
                            continue;
                        }
                        int cx = node.centerX();
                        int cy = node.centerY();
                        float room2grow = Math.min(Math.min(cx, g.width() - cx), Math.min(cy, g.height() - cy));
                        options.add(node);
                        scores.add(room.weight * (1f + room2grow));
                        meta.add(k);
                        meta.add(j);
                        meta.add(gap);
                    }
                }
            }
            if (options.size == 0) {
                return null;
            }
            float total = 0f;
            for (int i = 0; i < scores.size; i++) {
                total += scores.get(i);
            }
            float v = rng.nextFloat() * total;
            int chosen = options.size - 1;
            for (int i = 0; i < scores.size; i++) {
                v -= scores.get(i);
                if (v < 0f) {
                    chosen = i;
                    break;
                }
            }
            RoomGraph.Node node = options.get(chosen);
            int k = meta.get(chosen * 3);
            int j = meta.get(chosen * 3 + 1);
            int gap = meta.get(chosen * 3 + 2);
            Room.Connector out = from.room.connectors.get(k);
            Room.Connector in = node.room.connectors.get(j);
            graph.nodes.add(node);
            graph.link(from, node);
            from.used[k] = true;
            node.used[j] = true;
            if (gap > 0) {
                boolean horizontal = out.side == Room.Side.LEFT || out.side == Room.Side.RIGHT;
                corridors.add(new int[] {from.x + out.x, from.y + out.y, node.x + in.x, node.y + in.y, out.width,
                        horizontal ? 1 : 0});
            }
            return node;
        }

        /** Inside the grid's 1-cell frame and at least a cell from every placed room. */
        private static boolean fits(IntGrid g, RoomGraph graph, RoomGraph.Node n) {
            if (n.x < 1 || n.y < 1 || n.x + n.room.width > g.width() - 1 || n.y + n.room.height > g.height() - 1) {
                return false;
            }
            for (RoomGraph.Node o : graph.nodes) {
                if (n.x < o.x + o.room.width + 1 && o.x < n.x + n.room.width + 1
                        && n.y < o.y + o.room.height + 1 && o.y < n.y + n.room.height + 1) {
                    return false;
                }
            }
            return true;
        }

        private static void loops(RoomGraph graph, float chance, int[] corridor, Array<int[]> corridors,
                RandomXS rng) {
            if (chance <= 0f) {
                return;
            }
            for (RoomGraph.Node a : graph.nodes) {
                for (RoomGraph.Node b : graph.nodes) {
                    if (a == b || a.links.contains(b)) {
                        continue;
                    }
                    for (int i = 0; i < a.room.connectors.size; i++) {
                        Room.Connector ka = a.room.connectors.get(i);
                        if (a.used[i] || (ka.side != Room.Side.RIGHT && ka.side != Room.Side.UP)) {
                            continue;
                        }
                        for (int j = 0; j < b.room.connectors.size; j++) {
                            Room.Connector kb = b.room.connectors.get(j);
                            if (b.used[j] || kb.side != ka.side.opposite() || kb.width != ka.width) {
                                continue;
                            }
                            int ax = a.x + ka.x;
                            int ay = a.y + ka.y;
                            int bx = b.x + kb.x;
                            int by = b.y + kb.y;
                            boolean horizontal = ka.side == Room.Side.RIGHT;
                            int gap = horizontal ? bx - ax - 1 : by - ay - 1;
                            boolean aligned = horizontal ? ay == by : ax == bx;
                            if (aligned && gap >= corridor[0] && gap <= corridor[corridor.length - 1] + 4
                                    && !crosses(graph, ax, ay, bx, by, a, b) && rng.chance(chance)) {
                                a.used[i] = true;
                                b.used[j] = true;
                                graph.link(a, b);
                                corridors.add(new int[] {ax, ay, bx, by, ka.width, horizontal ? 1 : 0});
                            }
                        }
                    }
                }
            }
        }

        private static boolean crosses(RoomGraph graph, int ax, int ay, int bx, int by, RoomGraph.Node a,
                RoomGraph.Node b) {
            for (RoomGraph.Node n : graph.nodes) {
                if (n == a || n == b) {
                    continue;
                }
                int x0 = Math.min(ax, bx);
                int x1 = Math.max(ax, bx);
                int y0 = Math.min(ay, by);
                int y1 = Math.max(ay, by);
                if (x0 <= n.x + n.room.width && n.x <= x1 && y0 <= n.y + n.room.height && n.y <= y1) {
                    return true;
                }
            }
            return false;
        }

        /** A straight corridor between two connector cells, with walls on its sides. */
        private static void dig(GenContext c, int[] k, int floor, int wall) {
            boolean horizontal = k[5] == 1;
            int from = horizontal ? Math.min(k[0], k[2]) + 1 : Math.min(k[1], k[3]) + 1;
            int to = horizontal ? Math.max(k[0], k[2]) - 1 : Math.max(k[1], k[3]) - 1;
            int across = horizontal ? k[1] : k[0];
            int width = k[4];
            for (int s = from; s <= to; s++) {
                for (int w = -1; w <= width; w++) {
                    int x = horizontal ? s : across + w;
                    int y = horizontal ? across + w : s;
                    boolean side = w == -1 || w == width;
                    if (side) {
                        if (c.grid().get(x, y) != floor) {
                            cell(c, x, y, wall, "wallLayer", "wallTile");
                        }
                    } else {
                        cell(c, x, y, floor, "floorLayer", "floorTile");
                    }
                }
            }
        }
    }

    // ---- grid stitching -----------------------------------------------------------------------------

    static final class GridStitch extends RoomStep {
        private static final int L = 1;
        private static final int R = 2;
        private static final int U = 4;
        private static final int D = 8;

        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            RoomSet set = set(c);
            RandomXS rng = c.rng();
            int floor = c.kind("floor", "floor");
            int wall = c.kind("wall", "wall");
            int[] slots = p.has("slots") ? p.get("slots").asIntArray() : new int[] {4, 4};
            int cols = slots[0];
            int rows = slots[1];
            Room first = set.rooms().get(0);
            int sw = first.width;
            int sh = first.height;
            for (Room r : set.rooms()) {
                if (r.width != sw || r.height != sh) {
                    throw c.fail("grid stitching needs rooms of one size (" + r.id + " is " + r.width + "x"
                            + r.height + ", not " + sw + "x" + sh + ")");
                }
            }
            if (cols * sw > c.grid().width() || rows * sh > c.grid().height()) {
                throw c.fail(cols + "x" + rows + " slots of " + sw + "x" + sh + " do not fit the grid");
            }
            int[] needs = new int[cols * rows];
            boolean[] path = new boolean[cols * rows];
            int col = rng.nextInt(cols);
            int row = rows - 1;   // the top row (y up)
            int startCol = col;
            int dir = rng.nextBoolean() ? 1 : -1;
            path[row * cols + col] = true;
            while (true) {
                // three in five: along the row (one direction per row, so no slot twice), else down
                boolean down = rng.nextInt(5) >= 3 || col + dir < 0 || col + dir >= cols;
                if (!down) {
                    int next = col + dir;
                    needs[row * cols + col] |= dir > 0 ? R : L;
                    needs[row * cols + next] |= dir > 0 ? L : R;
                    col = next;
                    path[row * cols + col] = true;
                    continue;
                }
                if (row == 0) {
                    break;
                }
                needs[row * cols + col] |= D;
                needs[(row - 1) * cols + col] |= U;
                row--;
                path[row * cols + col] = true;
                dir = rng.nextBoolean() ? 1 : -1;
            }
            RoomGraph graph = new RoomGraph();
            RoomGraph.Node[] placed = new RoomGraph.Node[cols * rows];
            for (int r = 0; r < rows; r++) {
                for (int q = 0; q < cols; q++) {
                    int i = r * cols + q;
                    boolean isStart = r == rows - 1 && q == startCol;
                    boolean isExit = r == 0 && q == col;
                    Array<Room> candidates = new Array<>();
                    for (Room room : set.rooms()) {
                        if (!opens(room, needs[i])) {
                            continue;
                        }
                        if (isStart && !room.hasTag("start") && hasTagged(set, "start", needs[i])) {
                            continue;
                        }
                        if (isExit && !room.hasTag("exit") && hasTagged(set, "exit", needs[i])) {
                            continue;
                        }
                        if (!isStart && room.hasTag("start") || !isExit && room.hasTag("exit")) {
                            continue;
                        }
                        candidates.add(room);
                    }
                    Room room = pick(candidates, rng);
                    if (room == null) {
                        throw c.fail("no room opens " + openings(needs[i]) + " for slot " + q + "," + r);
                    }
                    RoomGraph.Node node = new RoomGraph.Node(room, q * sw, r * sh);
                    node.main = path[i];
                    placed[i] = node;
                    graph.nodes.add(node);
                    stamp(c, room, node.x, node.y, floor, wall, rng, terrain);
                    if (isStart) {
                        graph.start = node;
                    }
                    if (isExit) {
                        graph.exit = node;
                    }
                }
            }
            for (int r = 0; r < rows; r++) {
                for (int q = 0; q < cols; q++) {
                    int i = r * cols + q;
                    if ((needs[i] & R) != 0) {
                        graph.link(placed[i], placed[i + 1]);
                    }
                    if ((needs[i] & D) != 0) {
                        graph.link(placed[i], placed[i - cols]);
                    }
                }
            }
            frame(c, wall);
            graph.depths();
            finishTerrain(c);
            markIn(c, "start", graph.start, floor);
            markIn(c, "exit", graph.exit, floor);
            c.share("rooms", graph);
        }

        private static boolean hasTagged(RoomSet set, String tag, int needs) {
            for (Room r : set.rooms()) {
                if (r.hasTag(tag) && opens(r, needs)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean opens(Room room, int needs) {
            return ((needs & L) == 0 || room.opens(Room.Side.LEFT)) && ((needs & R) == 0 || room.opens(Room.Side.RIGHT))
                    && ((needs & U) == 0 || room.opens(Room.Side.UP)) && ((needs & D) == 0 || room.opens(Room.Side.DOWN));
        }

        private static String openings(int needs) {
            return ((needs & L) != 0 ? "left " : "") + ((needs & R) != 0 ? "right " : "")
                    + ((needs & U) != 0 ? "up " : "") + ((needs & D) != 0 ? "down" : "");
        }

        /** The level's outer frame is wall, so openings at the edge lead nowhere. */
        private static void frame(GenContext c, int wall) {
            IntGrid g = c.grid();
            for (int x = 0; x < g.width(); x++) {
                if (g.get(x, 0) != wall) {
                    cell(c, x, 0, wall, "wallLayer", "wallTile");
                }
                if (g.get(x, g.height() - 1) != wall) {
                    cell(c, x, g.height() - 1, wall, "wallLayer", "wallTile");
                }
            }
            for (int y = 0; y < g.height(); y++) {
                if (g.get(0, y) != wall) {
                    cell(c, 0, y, wall, "wallLayer", "wallTile");
                }
                if (g.get(g.width() - 1, y) != wall) {
                    cell(c, g.width() - 1, y, wall, "wallLayer", "wallTile");
                }
            }
        }
    }

    // ---- linear chains ------------------------------------------------------------------------------

    static final class ChainStitch extends RoomStep {
        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            RoomSet set = set(c);
            RandomXS rng = c.rng();
            int floor = c.kind("floor", "floor");
            int wall = c.kind("wall", "wall");
            int count = Math.max(2, p.getInt("count", 6));
            float difficulty = c.gen().difficulty;
            IntGrid g = c.grid();
            RoomGraph graph = new RoomGraph();
            Array<Room> starts = new Array<>();
            for (Room r : set.rooms()) {
                if (r.hasTag("start") && right(r) != null) {
                    starts.add(r);
                }
            }
            Room first = pick(starts, rng);
            if (first == null) {
                throw c.fail("no start segment (tag \"start\" with a right connector)");
            }
            RoomGraph.Node prev = new RoomGraph.Node(first, 0, Math.max(0, (g.height() - first.height) / 2));
            graph.nodes.add(prev);
            graph.start = prev;
            prev.main = true;
            for (int i = 1; i < count; i++) {
                boolean last = i == count - 1;
                Room.Connector out = right(prev.room);
                Array<Room> candidates = new Array<>();
                for (Room r : set.rooms()) {
                    Room.Connector in = left(r);
                    if (in == null || in.width != out.width || r.hasTag("start") || r.difficulty > difficulty) {
                        continue;
                    }
                    if (last != r.hasTag("exit") || (!last && right(r) == null)) {
                        continue;
                    }
                    int y = prev.y + out.y - in.y;
                    if (y < 0 || y + r.height > g.height() || prev.x + prev.room.width + r.width > g.width()) {
                        continue;
                    }
                    candidates.add(r);
                }
                Room room = pick(candidates, rng);
                if (room == null) {
                    throw c.fail("no " + (last ? "exit " : "") + "segment fits after " + i + " of " + count);
                }
                RoomGraph.Node node = new RoomGraph.Node(room, prev.x + prev.room.width,
                        prev.y + out.y - left(room).y);
                node.main = true;
                graph.nodes.add(node);
                graph.link(prev, node);
                prev = node;
            }
            graph.exit = prev;
            for (RoomGraph.Node n : graph.nodes) {
                stamp(c, n.room, n.x, n.y, floor, wall, rng, terrain);
            }
            graph.depths();
            finishTerrain(c);
            markIn(c, "start", graph.start, floor);
            markIn(c, "exit", graph.exit, floor);
            c.share("rooms", graph);
        }

        private static Room.Connector right(Room r) {
            for (Room.Connector k : r.connectors) {
                if (k.side == Room.Side.RIGHT) {
                    return k;
                }
            }
            return null;
        }

        private static Room.Connector left(Room r) {
            for (Room.Connector k : r.connectors) {
                if (k.side == Room.Side.LEFT) {
                    return k;
                }
            }
            return null;
        }
    }
}
