package dev.ember2d.kit.procgen.world;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldExit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generated worlds of rooms (F-080, ADR-030 12A): rooms of 1 x 1 to {@code maxRoom} screens on a grid of
 * {@code width} x {@code height} screens, a main path of {@code length} rooms from the start to the goal,
 * {@code branches} side rooms, {@code loops} extra joins, and the {@code locks} in order along the main path, each one's
 * item in a room the player reaches before it (side rooms preferred). Rooms are carved side on (kinds
 * {@link RoomGrids#MAP_KINDS}): solid border and floor, doorways where rooms join, one-way platform stairs up to upper
 * floors and ceiling holes, and a hole with a one-way platform in the floor of a room above. Locks are edge gates
 * ({@code requires} on the markers layer) on the lock's doorway; an ability lock also shapes the doorway: a
 * {@code ledge} ability ({@code double_jump} by default) raises it {@code ledge} cells above the floor, a {@code gap}
 * ability ({@code dash}) puts a pit before it. Every world is checked with {@link ProgressionCheck}; a world that is
 * not clean, or opens a lock before its item, is rejected and the next attempt (a derived seed) is tried.
 */
@PublicApi
public final class RoomsWorld {

    /** Kind IDs of {@link RoomGrids#MAP_KINDS}. */
    static final int EMPTY = 0;
    static final int WALL = 1;
    static final int PLATFORM = 2;

    /** The generator's parameters; public fields, read from JSON with {@link #fromJson}. */
    public static final class Params {
        /** The world's size in screens. */
        public int width = 8;
        public int height = 6;
        /** A screen's size in cells (a multiple of 2 high keeps the stairs even). */
        public int screenWidth = 20;
        public int screenHeight = 12;
        public int tileSize = 16;
        /** The largest room, in screens. */
        public int maxRoomWidth = 3;
        public int maxRoomHeight = 2;
        /** Rooms on the main path, start and goal included. */
        public int length = 8;
        public int branches = 3;
        public int loops = 1;
        /** Gating names in the order the player meets them. */
        public List<String> locks = new ArrayList<>();
        /** Ability names shaped as a raised doorway ({@code ledge} cells) or a pit ({@code gap} cells) before it. */
        public String ledgeAbility = "double_jump";
        public int ledge = 5;
        public String gapAbility = "dash";
        public int gap = 7;
        /** Cells between stair platforms (at most the jump height without abilities). */
        public int step = 2;
        /** The prefab (object {@code type}) of each lock's pickup, by name; default {@code pickup}. */
        public Map<String, String> pickups = new LinkedHashMap<>();
        public String goalType = "goal";
        public int attempts = 50;

        /** Reads {@code width}, {@code height}, ..., {@code locks} (array), {@code pickups} (object) from JSON. */
        public static Params fromJson(JsonValue j) {
            Params p = new Params();
            p.width = j.getInt("width", p.width);
            p.height = j.getInt("height", p.height);
            if (j.has("cells")) {
                p.width = j.get("cells").getInt(0);
                p.height = j.get("cells").getInt(1);
            }
            p.screenWidth = j.getInt("screenWidth", p.screenWidth);
            p.screenHeight = j.getInt("screenHeight", p.screenHeight);
            p.tileSize = j.getInt("tileSize", p.tileSize);
            p.maxRoomWidth = j.getInt("maxRoomWidth", p.maxRoomWidth);
            p.maxRoomHeight = j.getInt("maxRoomHeight", p.maxRoomHeight);
            p.length = j.getInt("length", p.length);
            p.branches = j.getInt("branches", p.branches);
            p.loops = j.getInt("loops", p.loops);
            if (j.has("locks")) {
                p.locks = new ArrayList<>(List.of(j.get("locks").asStringArray()));
            }
            p.ledgeAbility = j.getString("ledgeAbility", p.ledgeAbility);
            p.ledge = j.getInt("ledge", p.ledge);
            p.gapAbility = j.getString("gapAbility", p.gapAbility);
            p.gap = j.getInt("gap", p.gap);
            p.step = j.getInt("step", p.step);
            if (j.has("pickups")) {
                for (JsonValue e = j.get("pickups").child; e != null; e = e.next) {
                    p.pickups.put(e.name, e.asString());
                }
            }
            p.goalType = j.getString("goalType", p.goalType);
            p.attempts = j.getInt("attempts", p.attempts);
            return p;
        }

        /** Every problem with the values (empty when they are fine). */
        public List<String> problems() {
            List<String> out = new ArrayList<>();
            if (width < 1 || height < 1 || width * height > 4096) {
                out.add("cells: 1 to 4096 screens (was " + width + " x " + height + ")");
            }
            if (screenWidth < 12 || screenHeight < 10) {
                out.add("screen: at least 12 x 10 cells (was " + screenWidth + " x " + screenHeight + ")");
            }
            if (maxRoomWidth < 1 || maxRoomHeight < 1) {
                out.add("maxRoom: at least 1 x 1 screens");
            }
            if (length < 2) {
                out.add("length: at least 2 (start and goal)");
            }
            if (length + branches > width * height) {
                out.add("length + branches (" + (length + branches) + ") above the world's screens ("
                        + width * height + ")");
            }
            if (branches < 0 || loops < 0) {
                out.add("branches and loops: 0 or more");
            }
            if (locks.size() > length - 1) {
                out.add("locks: at most length - 1 (" + (length - 1) + "), was " + locks.size());
            }
            List<String> bad = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (String l : locks) {
                Requirements.parse(l, "locks", names, bad);
            }
            out.addAll(bad);
            if (step < 1 || step > 3) {
                out.add("step: 1 to 3 cells");
            }
            if (ledge < 1 || ledge > screenHeight - 6 || gap < 1 || gap > screenWidth - 6) {
                out.add("ledge and gap: 1 to the screen size less 6");
            }
            if (attempts < 1) {
                out.add("attempts: at least 1");
            }
            return out;
        }
    }

    /** A planned room: its place in screens (x right, y down as in the {@code .world} file) and its contents. */
    public static final class PlannedRoom {
        public final int index;
        public final String name;
        public final int gx;
        public final int gy;
        public final int sw;
        public final int sh;
        /** The main path position (0 = start), or -1 for a side room. */
        public int pathIndex = -1;
        /** How many locks lie between the start and this room. */
        public int zone;
        /** The room it branches from (side rooms), or -1. */
        public int parent = -1;
        /** No stairs (one screen high, joined only through its side walls): the room before a ledge lock. */
        public boolean flat;
        /** The lock names whose items are here. */
        public final List<String> items = new ArrayList<>();
        public IntGrid grid;
        public final PlacedObjects objects = new PlacedObjects();

        PlannedRoom(int index, int gx, int gy, int sw, int sh) {
            this.index = index;
            this.name = String.format(java.util.Locale.ROOT, "r%02d", index);
            this.gx = gx;
            this.gy = gy;
            this.sw = sw;
            this.sh = sh;
        }

        public boolean onPath() {
            return pathIndex >= 0;
        }
    }

    /**
     * Two rooms joined by a doorway: leaving {@code a} through its side {@code side} enters {@code b}, at the world
     * grid's screen row (LEFT, RIGHT) or column (UP, DOWN) {@code shared}; gated by {@code lock} or null.
     */
    public record Connection(int a, int b, WorldExit.Side side, int shared, String lock) {

        /** The doorway's screen along a room's edge: from its bottom for LEFT and RIGHT, from its left otherwise. */
        public int along(PlannedRoom r) {
            return side == WorldExit.Side.LEFT || side == WorldExit.Side.RIGHT ? r.gy + r.sh - 1 - shared
                    : shared - r.gx;
        }
    }

    private RoomsWorld() {
    }

    /**
     * Generates a world.
     *
     * @param profiles the player's reachabilities for the check (as for hand-made worlds)
     * @throws ProcgenDataException for bad parameters
     * @throws LevelGenerationException if no attempt gave a clean world
     */
    public static GeneratedWorld generate(Params p, long seed, AbilityProfiles profiles) {
        Objects.requireNonNull(p, "params");
        Objects.requireNonNull(profiles, "profiles");
        List<String> problems = p.problems();
        if (!problems.isEmpty()) {
            throw new ProcgenDataException("rooms_world", problems);
        }
        String last = "no attempt";
        List<Long> tried = new ArrayList<>();
        for (int attempt = 0; attempt < p.attempts; attempt++) {
            long s = attempt == 0 ? seed : seed ^ (0x9E3779B97F4A7C15L * attempt);
            tried.add(s);
            Attempt a = new Attempt(p, new RandomXS(s));
            String why = a.layout();
            if (why != null) {
                last = why;
                continue;
            }
            a.carve();
            GeneratedWorld world = new GeneratedWorld(p, seed, s, attempt + 1, a.rooms, a.connections);
            ProgressionCheck.Result r = ProgressionCheck.run(world.world(), world, profiles, a.rooms.get(0).name,
                    p.screenWidth / 2f, 3.5f, a.path.get(a.path.size() - 1).name);
            String bad = verdict(r, p);
            if (bad == null) {
                world.result = r;
                return world;
            }
            last = bad;
        }
        throw new LevelGenerationException("rooms_world", tried, "last attempt: " + last);
    }

    /** Null for a good world: clean, and each lock opened only after its item was taken. */
    private static String verdict(ProgressionCheck.Result r, Params p) {
        if (!r.clean()) {
            return r.problems().isEmpty() ? "goal not reached" : r.problems().get(0);
        }
        for (String lock : p.locks) {
            int take = -1;
            int open = -1;
            for (int i = 0; i < r.order().size(); i++) {
                String o = r.order().get(i);
                if (take < 0 && o.startsWith("take ") && o.contains(lock)) {
                    take = i;
                }
                if (open < 0 && o.startsWith("open ") && o.contains(lock)) {
                    open = i;
                }
            }
            if (take < 0 || open < 0 || open < take) {
                return "lock " + lock + " not after its item";
            }
        }
        return null;
    }

    // ---- one attempt ------------------------------------------------------------------------------------------

    private static final class Attempt {
        final Params p;
        final RandomXS rng;
        final int[] owner;
        final List<PlannedRoom> rooms = new ArrayList<>();
        final List<PlannedRoom> path = new ArrayList<>();
        final List<Connection> connections = new ArrayList<>();

        Attempt(Params p, RandomXS rng) {
            this.p = p;
            this.rng = rng;
            owner = new int[p.width * p.height];
            java.util.Arrays.fill(owner, -1);
        }

        /** Null when the layout worked, else why not. */
        String layout() {
            int sx = rng.nextInt(p.width);
            int sy = p.height / 2 + rng.nextInt((p.height + 1) / 2);
            // locks along the main path: lock k sits on the join into path room at[k]
            int n = p.locks.size();
            int[] at = new int[n];
            for (int k = 0; k < n; k++) {
                at[k] = Math.max(k + 1, Math.min(p.length - 1, Math.round((k + 1) * (p.length - 1f) / (n + 1)) + 1));
                if (k > 0 && at[k] <= at[k - 1]) {
                    at[k] = at[k - 1] + 1;
                }
                if (at[k] > p.length - 1) {
                    return "locks do not fit on the main path";
                }
            }
            PlannedRoom start = place(sx, Math.min(p.height - 1, sy), 1, 1);
            start.pathIndex = 0;
            path.add(start);
            String ledgeLock = Requirements.ABILITY + ":" + p.ledgeAbility;
            for (int k = 0; k < n; k++) {
                if (p.locks.get(k).equals(ledgeLock) && at[k] == 1) {
                    start.flat = true;
                }
            }
            for (int i = 1; i < p.length; i++) {
                boolean shaped = false;   // a ledge or gap lock needs a doorway in a side wall
                boolean flat = false;     // the room before a ledge: no stairs to climb around the ledge
                for (int k = 0; k < n; k++) {
                    String l = p.locks.get(k);
                    shaped |= at[k] == i && (l.equals(ledgeLock) || l.equals(Requirements.ABILITY + ":" + p.gapAbility));
                    flat |= at[k] == i + 1 && l.equals(ledgeLock);
                }
                PlannedRoom next = grow(path.get(i - 1), i == p.length - 1, shaped || flat || path.get(i - 1).flat,
                        flat);
                if (next == null) {
                    return "no room for the main path at room " + i;
                }
                next.pathIndex = i;
                next.flat = flat;
                path.add(next);
            }
            for (PlannedRoom r : path) {
                int z = 0;
                while (z < n && at[z] <= r.pathIndex) {
                    z++;
                }
                r.zone = z;
            }
            for (int i = 1; i < path.size(); i++) {
                String lock = null;
                for (int k = 0; k < n; k++) {
                    if (at[k] == i) {
                        lock = p.locks.get(k);
                    }
                }
                join(path.get(i - 1), path.get(i), lock);
            }
            for (int b = 0; b < p.branches; b++) {
                boolean done = false;
                for (int tries = 0; tries < 12 && !done; tries++) {
                    PlannedRoom from = path.get(rng.nextInt(path.size() - 1));
                    PlannedRoom side = grow(from, false, from.flat, false);
                    if (side != null) {
                        side.zone = from.zone;
                        side.parent = from.index;
                        join(from, side, null);
                        done = true;
                    }
                }
            }
            loops();
            // each lock's item: a side room of the zone before it with nothing yet, else a path room of that zone
            for (int k = 0; k < n; k++) {
                PlannedRoom home = null;
                List<PlannedRoom> candidates = new ArrayList<>();
                for (PlannedRoom r : rooms) {
                    if (r.zone == k && !r.onPath() && r.items.isEmpty()) {
                        candidates.add(r);
                    }
                }
                if (candidates.isEmpty()) {
                    for (PlannedRoom r : rooms) {
                        if (r.zone == k && r.onPath() && r.items.isEmpty() && r.pathIndex < at[k] - 0) {
                            candidates.add(r);
                        }
                    }
                }
                if (candidates.isEmpty()) {
                    for (PlannedRoom r : rooms) {
                        if (r.zone == k) {
                            candidates.add(r);
                        }
                    }
                }
                home = candidates.get(rng.nextInt(candidates.size()));
                home.items.add(p.locks.get(k));
            }
            return null;
        }

        private PlannedRoom place(int gx, int gy, int sw, int sh) {
            PlannedRoom r = new PlannedRoom(rooms.size(), gx, gy, sw, sh);
            rooms.add(r);
            for (int y = gy; y < gy + sh; y++) {
                for (int x = gx; x < gx + sw; x++) {
                    owner[y * p.width + x] = r.index;
                }
            }
            return r;
        }

        private boolean free(int gx, int gy, int sw, int sh) {
            if (gx < 0 || gy < 0 || gx + sw > p.width || gy + sh > p.height) {
                return false;
            }
            for (int y = gy; y < gy + sh; y++) {
                for (int x = gx; x < gx + sw; x++) {
                    if (owner[y * p.width + x] >= 0) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** A new room beside {@code from}, or null when none fits after some tries. */
        private PlannedRoom grow(PlannedRoom from, boolean goal, boolean sideways, boolean flat) {
            for (int tries = 0; tries < 40; tries++) {
                int sw = goal ? 1 : 1 + (rng.chance(0.35f) ? rng.nextInt(p.maxRoomWidth) : 0);
                int sh = goal || flat ? 1 : 1 + (rng.chance(0.25f) ? rng.nextInt(p.maxRoomHeight) : 0);
                WorldExit.Side side = switch (rng.nextInt(sideways ? 7 : 10)) {
                    case 0, 1, 2 -> WorldExit.Side.LEFT;
                    case 3, 4, 5, 6 -> WorldExit.Side.RIGHT;
                    case 7, 8 -> WorldExit.Side.UP;
                    default -> WorldExit.Side.DOWN;
                };
                int gx;
                int gy;
                switch (side) {
                    case RIGHT -> {
                        gx = from.gx + from.sw;
                        gy = from.gy - sh + 1 + rng.nextInt(from.sh + sh - 1);
                    }
                    case LEFT -> {
                        gx = from.gx - sw;
                        gy = from.gy - sh + 1 + rng.nextInt(from.sh + sh - 1);
                    }
                    case UP -> {
                        gy = from.gy - sh;
                        gx = from.gx - sw + 1 + rng.nextInt(from.sw + sw - 1);
                    }
                    default -> {
                        gy = from.gy + from.sh;
                        gx = from.gx - sw + 1 + rng.nextInt(from.sw + sw - 1);
                    }
                }
                if (free(gx, gy, sw, sh)) {
                    return place(gx, gy, sw, sh);
                }
            }
            return null;
        }

        /** Joins two touching rooms at a random shared screen. */
        private void join(PlannedRoom a, PlannedRoom b, String lock) {
            WorldExit.Side side;
            int lo;
            int hi;
            boolean sideBySide = (a.gx + a.sw == b.gx || b.gx + b.sw == a.gx)
                    && Math.max(a.gy, b.gy) < Math.min(a.gy + a.sh, b.gy + b.sh);
            if (sideBySide) {
                side = a.gx + a.sw == b.gx ? WorldExit.Side.RIGHT : WorldExit.Side.LEFT;
                lo = Math.max(a.gy, b.gy);
                hi = Math.min(a.gy + a.sh, b.gy + b.sh) - 1;
            } else {
                side = a.gy + a.sh == b.gy ? WorldExit.Side.DOWN : WorldExit.Side.UP;
                lo = Math.max(a.gx, b.gx);
                hi = Math.min(a.gx + a.sw, b.gx + b.sw) - 1;
            }
            int shared = lo + rng.nextInt(hi - lo + 1);
            connections.add(new Connection(a.index, b.index, side, shared, lock));
        }

        private void loops() {
            List<int[]> pairs = new ArrayList<>();
            for (int i = 0; i < rooms.size(); i++) {
                for (int j = i + 1; j < rooms.size(); j++) {
                    PlannedRoom a = rooms.get(i);
                    PlannedRoom b = rooms.get(j);
                    boolean stacked = !(a.gx + a.sw == b.gx || b.gx + b.sw == a.gx);
                    if (a.zone == b.zone && touching(a, b) && !joined(i, j) && !(stacked && (a.flat || b.flat))) {
                        pairs.add(new int[] {i, j});
                    }
                }
            }
            for (int k = 0; k < p.loops && !pairs.isEmpty(); k++) {
                int[] pair = pairs.remove(rng.nextInt(pairs.size()));
                join(rooms.get(pair[0]), rooms.get(pair[1]), null);
            }
        }

        private static boolean touching(PlannedRoom a, PlannedRoom b) {
            boolean sideBySide = (a.gx + a.sw == b.gx || b.gx + b.sw == a.gx)
                    && Math.max(a.gy, b.gy) < Math.min(a.gy + a.sh, b.gy + b.sh);
            boolean stacked = (a.gy + a.sh == b.gy || b.gy + b.sh == a.gy)
                    && Math.max(a.gx, b.gx) < Math.min(a.gx + a.sw, b.gx + b.sw);
            return sideBySide || stacked;
        }

        private boolean joined(int i, int j) {
            for (Connection c : connections) {
                if (c.a() == i && c.b() == j || c.a() == j && c.b() == i) {
                    return true;
                }
            }
            return false;
        }

        // ---- carving ----

        void carve() {
            for (PlannedRoom r : rooms) {
                new Carver(p, r, rng.split(r.name)).carve(connections);
            }
        }
    }

    /** Carves one room side on. */
    private static final class Carver {
        final Params p;
        final PlannedRoom r;
        final RandomXS rng;
        final int w;
        final int h;
        final IntGrid g;
        /** Columns kept clear on the floor (holes, pits, raised doorways) for pickups. */
        final boolean[] busy;

        Carver(Params p, PlannedRoom r, RandomXS rng) {
            this.p = p;
            this.r = r;
            this.rng = rng;
            w = r.sw * p.screenWidth;
            h = r.sh * p.screenHeight;
            g = new IntGrid(w, h);
            busy = new boolean[w];
            r.grid = g;
        }

        void carve(List<Connection> all) {
            g.fill(EMPTY);
            g.fill(0, 0, w, 3, WALL);              // floor, three thick (the stand line is y = 3)
            g.fill(0, h - 1, w, 1, WALL);          // ceiling
            g.fill(0, 0, 1, h, WALL);
            g.fill(w - 1, 0, 1, h, WALL);
            for (int s = 1; s < r.sh; s++) {       // upper floors: one-way platforms
                g.fill(1, s * p.screenHeight, w - 2, 1, PLATFORM);
            }
            boolean raisedLeft = false;
            boolean raisedRight = false;
            String ledgeLock = Requirements.ABILITY + ":" + p.ledgeAbility;
            for (Connection c : all) {
                if (ledgeLock.equals(c.lock()) && (c.a() == r.index || c.b() == r.index)) {
                    WorldExit.Side side = c.a() == r.index ? c.side() : opposite(c.side());
                    raisedLeft |= side == WorldExit.Side.LEFT;
                    raisedRight |= side == WorldExit.Side.RIGHT;
                }
            }
            if (r.sh > 1) {   // stairs to the upper floors, away from a raised doorway
                stairs(raisedRight && !raisedLeft ? w / 4 : raisedLeft && !raisedRight ? w * 3 / 4 : w / 2, h - 2);
            }
            for (Connection c : all) {
                if (c.a() == r.index) {
                    door(c.side(), c.along(r), c.lock(), true);
                } else if (c.b() == r.index) {
                    door(opposite(c.side()), c.along(r), c.lock(), false);
                }
            }
            if (r.pathIndex == 0) {
                PlacedObjects.PlacedObject start = r.objects.add("start", p.screenWidth / 2f + 0.5f, 3.5f);
                start.layer = "markers";
                start.name = "start";
            }
            for (String item : r.items) {
                int x = floorSpot();
                PlacedObjects.PlacedObject o = r.objects.add(p.pickups.getOrDefault(item, "pickup"), x + 0.5f,
                        3.5f);
                o.name = item.replace(':', '-');
                o.properties.put(Requirements.GRANTS, item);
            }
            if (r.pathIndex == p.length - 1) {
                int x = floorSpot();
                PlacedObjects.PlacedObject o = r.objects.add(p.goalType, x + 0.5f, 3.5f);
                o.name = "goal";
            }
        }

        private static WorldExit.Side opposite(WorldExit.Side s) {
            return switch (s) {
                case LEFT -> WorldExit.Side.RIGHT;
                case RIGHT -> WorldExit.Side.LEFT;
                case UP -> WorldExit.Side.DOWN;
                case DOWN -> WorldExit.Side.UP;
            };
        }

        /** A floor column for a pickup: away from walls, holes, pits and raised doorways. */
        private int floorSpot() {
            for (int tries = 0; tries < 60; tries++) {
                int x = 4 + rng.nextInt(Math.max(1, w - 8));
                boolean clear = true;
                for (int dx = -1; dx <= 1; dx++) {
                    clear &= !busy[x + dx];
                }
                if (clear && g.get(x, 3) == EMPTY && g.get(x, 2) == WALL) {
                    busy[x] = true;
                    return x;
                }
            }
            return w / 2;
        }

        /** Platforms every {@code step} cells from the floor up to the stand line {@code top}, near column cx. */
        private void stairs(int cx, int top) {
            boolean left = true;
            int stand = 3 + p.step;
            while (stand < top) {
                int x0 = left ? cx - 4 : cx + 1;
                g.fill(Math.max(1, x0), stand - 1, 4, 1, PLATFORM);
                left = !left;
                stand += p.step;
            }
        }

        /** Opens a doorway on a side at a screen along it; {@code before} is the side the player comes from. */
        void door(WorldExit.Side side, int along, String lock, boolean before) {
            boolean ledge = lock != null && lock.equals(Requirements.ABILITY + ":" + p.ledgeAbility);
            boolean gap = lock != null && lock.equals(Requirements.ABILITY + ":" + p.gapAbility);
            switch (side) {
                case LEFT, RIGHT -> {
                    boolean right = side == WorldExit.Side.RIGHT;
                    int x = right ? w - 1 : 0;
                    int base = along * p.screenHeight + (along == 0 ? 3 : 1);
                    int raise = ledge ? p.ledge : 0;
                    if (raise > 0) {   // a block under the raised doorway, on both sides
                        int bx = right ? w - 4 : 1;
                        g.fill(bx, base, 3, raise, WALL);
                        mark(bx, 3);
                    }
                    g.fill(x, base + raise, 1, 3, EMPTY);
                    if (gap && before && along == 0) {   // a pit before the doorway
                        int px = right ? w - 1 - p.gap : 1;
                        g.fill(px, 1, p.gap, 2, EMPTY);
                        mark(px, p.gap);
                    }
                    if (lock != null && before) {
                        gate(x + 0.5f, base + raise + 1.5f, lock);
                    }
                }
                case UP -> {
                    int hx = along * p.screenWidth + p.screenWidth / 2;
                    g.fill(hx - 1, h - 1, 3, 1, EMPTY);
                    stairs(hx, h - 2);
                    g.fill(hx - 1, h - 3, 3, 1, PLATFORM);   // the last step, right under the hole
                    if (lock != null && before) {
                        gate(hx + 0.5f, h - 0.5f, lock);
                    }
                }
                case DOWN -> {
                    int hx = along * p.screenWidth + p.screenWidth / 2;
                    g.fill(hx - 1, 0, 3, 3, EMPTY);
                    g.fill(hx - 1, 0, 3, 1, PLATFORM);       // lands the player coming up; drop through to go down
                    mark(hx - 1, 3);
                    if (lock != null && before) {
                        gate(hx + 0.5f, 0.5f, lock);
                    }
                }
            }
        }

        private void mark(int x0, int n) {
            for (int x = Math.max(0, x0 - 1); x < Math.min(w, x0 + n + 1); x++) {
                busy[x] = true;
            }
        }

        private void gate(float x, float y, String lock) {
            PlacedObjects.PlacedObject o = r.objects.add("gate", x, y);
            o.layer = "markers";
            o.name = "lock-" + lock.replace(':', '-');
            o.properties.put(Requirements.REQUIRES, lock);
        }
    }
}
