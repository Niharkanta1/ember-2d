package dev.ember2d.kit.procgen.world;

import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.check.Reachability;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Can a world of rooms be finished (F-080, ADR-030 12A)? Simulates play from the start: the cells the player reaches
 * in each room with the abilities held ({@link AbilityProfiles}), pickups in reached cells ({@code grants}), and the
 * room edges and doors whose {@code requires} hold, until nothing changes. Free ways (abilities, flags, keys that are
 * not used up, locks already open) are always taken before a key is used.
 *
 * <p>Gating data, on Tiled objects of the room maps (hand-made and generated worlds alike):
 * <ul>
 *   <li>a door (an object with {@code exit}) or an <em>edge gate</em> (an object with {@code requires} and no
 *       {@code exit} or {@code grants}, touching a room edge where the world has a neighbour; it gates that edge
 *       both ways) needs every name in its {@code requires};
 *   <li>a pickup (an object with {@code grants}) gives its names: abilities and flags are kept, keys are counted and
 *       used up by a lock unless the lock has {@code consumes = false}.
 * </ul>
 * Doors lead one way (from the room they are in); a way back needs a door in the other room. The result lists the
 * order of discovery, what stays unreachable and why, and possible soft locks (two locks of a colour open to one key).
 */
@PublicApi
public final class ProgressionCheck {

    /**
     * What the check found.
     *
     * @param finishable the goal room (or, without one, every room) is reached
     * @param order rooms entered, pickups taken and locks opened, in the order of discovery
     * @param problems why rooms or pickups stay unreachable, and possible soft locks (empty for a clean world)
     * @param backtracks locks opened in a room other than the one where the last item they need was found
     * @param unreachableRooms rooms never entered, by name
     * @param granted every name a pickup gave
     */
    public record Result(boolean finishable, List<String> order, List<String> problems, int backtracks,
            Set<String> unreachableRooms, Set<String> granted) {

        /** Finishable and without problems (the generator's test). */
        public boolean clean() {
            return finishable && problems.isEmpty();
        }
    }

    private ProgressionCheck() {
    }

    /** Checks the whole world: finishable when every room is reached. Start position in the start room's cells. */
    public static Result run(MapWorld world, RoomGrids rooms, AbilityProfiles profiles, String startRoom,
            float startX, float startY) {
        return run(world, rooms, profiles, startRoom, startX, startY, null);
    }

    /**
     * Checks the world; finishable when {@code goalRoom} is reached (null: every room).
     *
     * @throws ProcgenDataException for malformed gating names or an unknown start room
     */
    public static Result run(MapWorld world, RoomGrids rooms, AbilityProfiles profiles, String startRoom,
            float startX, float startY, String goalRoom) {
        return new Sim(world, rooms, profiles).run(startRoom, startX, startY, goalRoom);
    }

    // ---- simulation ---------------------------------------------------------------------------------------

    private static final class Room {
        final WorldRoom room;
        final IntGrid grid;
        final CellKinds kinds;
        final boolean[] solid;
        final int w;
        final int h;
        final float cw;
        final float ch;
        final List<RoomObject> objects;
        final List<Link> links = new ArrayList<>();
        final List<Pickup> pickups = new ArrayList<>();
        final List<RoomObject> gates = new ArrayList<>();
        final boolean[] reached;
        final IntArray seeds = new IntArray();
        final Set<Integer> seedSet = new java.util.HashSet<>();
        int computedSeeds;
        Reachability computedWith;
        boolean entered;

        Room(WorldRoom room, RoomGrids grids) {
            this.room = room;
            grid = Objects.requireNonNull(grids.grid(room), "grid of room " + room.name());
            kinds = grids.kinds(room);
            w = grid.width();
            h = grid.height();
            cw = room.width() / w;
            ch = room.height() / h;
            objects = grids.objects(room);
            reached = new boolean[w * h];
            solid = new boolean[kinds.size()];
            int wall = kinds.find("wall");
            if (wall >= 0) {
                solid[wall] = true;
            }
        }

        boolean blocked(int x, int y) {
            int k = grid.get(x, y);
            return k >= 0 && k < solid.length && solid[k];
        }

        String name() {
            return room.name();
        }
    }

    /** A way out of a room: an edge exit or a door. */
    private static final class Link {
        final Room from;
        final Room to;
        final WorldExit exit;
        final RoomObject door;
        final String lockId;
        final List<String> requires = new ArrayList<>();
        boolean consumes = true;

        Link(Room from, Room to, WorldExit exit, RoomObject door, String lockId) {
            this.from = from;
            this.to = to;
            this.exit = exit;
            this.door = door;
            this.lockId = lockId;
        }

        String label() {
            return door != null ? "door " + door.label() + " " + from.name() + " -> " + to.name()
                    : from.name() + " -> " + to.name();
        }
    }

    private static final class Pickup {
        final Room room;
        final RoomObject object;
        final List<String> grants;
        boolean taken;

        Pickup(Room room, RoomObject object, List<String> grants) {
            this.room = room;
            this.object = object;
            this.grants = grants;
        }
    }

    private static final class Sim {
        final MapWorld world;
        final AbilityProfiles profiles;
        final Map<String, Room> rooms = new LinkedHashMap<>();
        final List<String> order = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        final Set<String> abilities = new TreeSet<>();
        final Set<String> flags = new TreeSet<>();
        final Map<String, Integer> keys = new HashMap<>();
        final Map<String, Integer> keysFound = new HashMap<>();
        final Set<String> granted = new LinkedHashSet<>();
        final Map<String, Room> grantedIn = new HashMap<>();
        final Map<String, Integer> grantedAt = new HashMap<>();
        final Set<String> opened = new java.util.HashSet<>();
        final Set<String> softLocked = new java.util.HashSet<>();
        int backtracks;
        int[] scratch = new int[0];

        Sim(MapWorld world, RoomGrids grids, AbilityProfiles profiles) {
            this.world = Objects.requireNonNull(world, "world");
            this.profiles = Objects.requireNonNull(profiles, "profiles");
            Objects.requireNonNull(grids, "rooms");
            for (WorldRoom r : world.rooms()) {
                rooms.put(r.name(), new Room(r, grids));
            }
            List<String> bad = new ArrayList<>();
            for (Room r : rooms.values()) {
                readObjects(r, bad);
            }
            for (Room r : rooms.values()) {
                for (WorldExit e : world.exits(r.room)) {
                    Link l = new Link(r, rooms.get(e.to().name()), e, null, edgeId(e));
                    gateEdge(l, e);
                    r.links.add(l);
                }
            }
            if (!bad.isEmpty()) {
                throw new ProcgenDataException(world.source(), bad);
            }
        }

        private void readObjects(Room r, List<String> bad) {
            for (RoomObject o : r.objects) {
                String where = "room \"" + r.name() + "\" object " + o.label();
                String exit = o.property(dev.ember2d.tilemap.MapWorld.EXIT);
                List<String> requires = new ArrayList<>();
                Requirements.parse(o.property(Requirements.REQUIRES), where, requires, bad);
                List<String> grants = new ArrayList<>();
                Requirements.parse(o.property(Requirements.GRANTS), where, grants, bad);
                if (exit != null && !exit.isBlank()) {
                    Room to = rooms.get(exit);
                    if (to == null) {
                        problems.add("door " + o.label() + " in \"" + r.name() + "\" leads to \"" + exit
                                + "\", which is not in the world");
                        continue;
                    }
                    Link l = new Link(r, to, null, o, "door " + r.name() + "/" + o.label());
                    l.requires.addAll(requires);
                    l.consumes = !"false".equalsIgnoreCase(o.property(Requirements.CONSUMES));
                    r.links.add(l);
                } else if (!grants.isEmpty()) {
                    r.pickups.add(new Pickup(r, o, grants));
                } else if (!requires.isEmpty()) {
                    r.gates.add(o);
                }
            }
        }

        /** The gates of both rooms touching an edge exit (within one cell of the edge, overlapping its stretch). */
        private void gateEdge(Link l, WorldExit e) {
            float[] seg = segment(e);
            for (Room r : List.of(l.from, l.to)) {
                for (RoomObject g : r.gates) {
                    float x0 = r.room.x() + g.x() * r.cw;
                    float y0 = r.room.y() + g.y() * r.ch;
                    float x1 = x0 + Math.max(g.width(), 0.001f) * r.cw;
                    float y1 = y0 + Math.max(g.height(), 0.001f) * r.ch;
                    boolean near = x1 >= seg[0] - r.cw && x0 <= seg[2] + r.cw && y1 >= seg[1] - r.ch
                            && y0 <= seg[3] + r.ch;
                    boolean overlaps = seg[0] == seg[2] ? y1 > seg[1] && y0 < seg[3] : x1 > seg[0] && x0 < seg[2];
                    if (near && overlaps) {
                        for (String n : Requirements.parse(g.property(Requirements.REQUIRES), r.name())) {
                            if (!l.requires.contains(n)) {
                                l.requires.add(n);
                            }
                        }
                        if ("false".equalsIgnoreCase(g.property(Requirements.CONSUMES))) {
                            l.consumes = false;
                        }
                    }
                }
            }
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

        /** The same ID from both sides of an edge. */
        private static String edgeId(WorldExit e) {
            float[] s = segment(e);
            String a = e.from().name();
            String b = e.to().name();
            return "edge " + (a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a) + " " + Math.round(s[0] * 100f) + ","
                    + Math.round(s[1] * 100f) + "," + Math.round(s[2] * 100f) + "," + Math.round(s[3] * 100f);
        }

        Result run(String startRoom, float startX, float startY, String goalRoom) {
            Room start = rooms.get(startRoom);
            if (start == null) {
                throw new ProcgenDataException(world.source(), List.of("no start room \"" + startRoom + "\""));
            }
            if (goalRoom != null && !rooms.containsKey(goalRoom)) {
                throw new ProcgenDataException(world.source(), List.of("no goal room \"" + goalRoom + "\""));
            }
            int sx = clamp((int) Math.floor(startX), start.w);
            int sy = clamp((int) Math.floor(startY), start.h);
            addSeed(start, sy * start.w + sx);
            enterRoom(start);
            List<Link> blocked = new ArrayList<>();
            while (true) {
                Reachability reach = profiles.forAbilities(abilities);
                for (Room r : rooms.values()) {
                    update(r, reach);
                }
                if (takePickups()) {
                    continue;
                }
                boolean progress = false;
                List<Link> keyLocks = new ArrayList<>();
                blocked.clear();
                for (Room r : rooms.values()) {
                    if (!r.entered) {
                        continue;
                    }
                    for (Link l : r.links) {
                        IntArray seeds = crossing(l, reach);
                        if (seeds.isEmpty()) {
                            continue;
                        }
                        if (opened.contains(l.lockId) || l.requires.isEmpty()) {
                            progress |= enter(l, seeds);
                        } else if (!holds(l)) {
                            blocked.add(l);
                        } else if (usesKey(l)) {
                            keyLocks.add(l);
                        } else {
                            open(l);
                            progress |= enter(l, seeds);
                        }
                    }
                }
                if (progress) {
                    continue;
                }
                if (keyLocks.isEmpty()) {
                    break;
                }
                softLocks(keyLocks);
                Link l = keyLocks.get(0);
                for (String n : l.requires) {
                    if (Requirements.isKey(n)) {
                        keys.merge(n, -1, Integer::sum);
                    }
                }
                open(l);
                enter(l, crossing(l, reach));
            }
            return result(blocked, goalRoom);
        }

        private void open(Link l) {
            opened.add(l.lockId);
            order.add("open " + String.join(", ", l.requires) + ": " + l.label());
            // the room where the last-found item this lock needs was taken
            Room latest = null;
            int seq = -1;
            for (String n : l.requires) {
                Integer at = grantedAt.get(n);
                if (at != null && at > seq) {
                    seq = at;
                    latest = grantedIn.get(n);
                }
            }
            if (latest != null && latest != l.from) {
                backtracks++;
            }
        }

        private boolean holds(Link l) {
            for (String n : l.requires) {
                if (Requirements.isKey(n) ? keys.getOrDefault(n, 0) <= 0
                        : Requirements.isAbility(n) ? !abilities.contains(Requirements.bare(n)) : !flags.contains(n)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean usesKey(Link l) {
            if (!l.consumes) {
                return false;
            }
            for (String n : l.requires) {
                if (Requirements.isKey(n)) {
                    return true;
                }
            }
            return false;
        }

        /** Two or more closed locks of a colour open to fewer keys: using a key on the wrong one may strand the player. */
        private void softLocks(List<Link> keyLocks) {
            Map<String, Set<String>> byKey = new LinkedHashMap<>();
            Map<String, List<String>> labels = new LinkedHashMap<>();
            for (Link l : keyLocks) {
                for (String n : l.requires) {
                    if (Requirements.isKey(n) && byKey.computeIfAbsent(n, k -> new LinkedHashSet<>()).add(l.lockId)) {
                        labels.computeIfAbsent(n, k -> new ArrayList<>()).add(l.label());
                    }
                }
            }
            for (Map.Entry<String, Set<String>> e : byKey.entrySet()) {
                int held = keys.getOrDefault(e.getKey(), 0);
                if (e.getValue().size() > held && softLocked.add(e.getKey())) {
                    problems.add("soft lock: " + e.getValue().size() + " locks need " + e.getKey() + " ("
                            + String.join("; ", labels.get(e.getKey())) + ") with " + held + " held: opening the "
                            + "wrong one may leave the world unfinishable");
                }
            }
        }

        private boolean takePickups() {
            boolean any = false;
            for (Room r : rooms.values()) {
                if (!r.entered) {
                    continue;
                }
                for (Pickup p : r.pickups) {
                    if (p.taken || !covered(r, p.object)) {
                        continue;
                    }
                    p.taken = true;
                    any = true;
                    for (String n : p.grants) {
                        granted.add(n);
                        grantedIn.put(n, r);
                        grantedAt.put(n, grantedAt.size() + order.size());
                        if (Requirements.isKey(n)) {
                            keys.merge(n, 1, Integer::sum);
                            keysFound.merge(n, 1, Integer::sum);
                        } else if (Requirements.isAbility(n)) {
                            abilities.add(Requirements.bare(n));
                        } else {
                            flags.add(n);
                        }
                    }
                    order.add("take " + String.join(", ", p.grants) + " in " + r.name());
                }
            }
            return any;
        }

        private static boolean covered(Room r, RoomObject o) {
            int x0 = Math.max(0, (int) Math.floor(o.x()));
            int y0 = Math.max(0, (int) Math.floor(o.y()));
            int x1 = Math.min(r.w - 1, (int) Math.ceil(o.x() + o.width()) - (o.width() > 0f ? 1 : 0));
            int y1 = Math.min(r.h - 1, (int) Math.ceil(o.y() + o.height()) - (o.height() > 0f ? 1 : 0));
            for (int y = y0; y <= Math.max(y0, y1); y++) {
                for (int x = x0; x <= Math.max(x0, x1); x++) {
                    if (x < r.w && y < r.h && o.covers(x, y) && r.reached[y * r.w + x]) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** The seeds in the target room for the reached cells on this link's side; empty if it cannot be used. */
        private IntArray crossing(Link l, Reachability reach) {
            IntArray out = new IntArray();
            Room a = l.from;
            Room b = l.to;
            if (l.door != null) {
                if (covered(a, l.door)) {
                    out.add(arrival(b, l.door.property(MapWorld.TO)));
                }
                return out;
            }
            WorldExit e = l.exit;
            boolean vertical = e.side() == WorldExit.Side.LEFT || e.side() == WorldExit.Side.RIGHT;
            float cell = vertical ? a.ch : a.cw;
            int from = Math.max(0, (int) Math.floor(e.start() / cell + 0.001f));
            int to = Math.min((vertical ? a.h : a.w) - 1, (int) Math.ceil(e.end() / cell - 0.001f) - 1);
            for (int i = from; i <= to; i++) {
                int ax;
                int ay;
                boolean ok;
                switch (e.side()) {
                    case LEFT -> {
                        ax = 0;
                        ay = i;
                        ok = a.reached[ay * a.w + ax];
                    }
                    case RIGHT -> {
                        ax = a.w - 1;
                        ay = i;
                        ok = a.reached[ay * a.w + ax];
                    }
                    case UP -> {
                        ax = i;
                        ay = a.h - 1;
                        ok = a.reached[ay * a.w + ax];
                    }
                    default -> {
                        ax = i;
                        ay = 0;
                        ok = fallsOut(a, i);
                    }
                }
                if (!ok) {
                    continue;
                }
                float wx = a.room.x() + (ax + 0.5f) * a.cw;
                float wy = a.room.y() + (ay + 0.5f) * a.ch;
                int bx = clamp((int) Math.floor((wx - b.room.x()) / b.cw), b.w);
                int by = clamp((int) Math.floor((wy - b.room.y()) / b.ch), b.h);
                switch (e.side()) {
                    case LEFT -> bx = b.w - 1;
                    case RIGHT -> bx = 0;
                    case DOWN -> by = b.h - 1;
                    case UP -> {
                        by = 0;
                        int rise = reach.rise();
                        while (by + 1 < b.h && by + 1 <= rise && !b.blocked(bx, by + 1)) {
                            by++;
                        }
                    }
                }
                if (!b.blocked(bx, by)) {
                    int s = by * b.w + bx;
                    if (!out.contains(s)) {
                        out.add(s);
                    }
                }
            }
            return out;
        }

        /** A column of the bottom row the player drops through: open below a reached cell in it or beside it. */
        private static boolean fallsOut(Room a, int x) {
            for (int y = 0; y < a.h; y++) {
                if (a.blocked(x, y)) {
                    return false;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx;
                    if (nx >= 0 && nx < a.w && a.reached[y * a.w + nx] && (dx == 0 || !a.blocked(x, y))) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Where a door arrives: the named object (else {@code arrive}) in the target, else the room's centre. */
        private static int arrival(Room b, String name) {
            String want = name == null || name.isBlank() ? MapWorld.ARRIVE : name;
            for (RoomObject o : b.objects) {
                if (want.equals(o.name())) {
                    int x = clamp((int) Math.floor(o.x() + o.width() / 2f), b.w);
                    int y = clamp((int) Math.floor(o.y() + o.height() / 2f), b.h);
                    return y * b.w + x;
                }
            }
            return (b.h / 2) * b.w + b.w / 2;
        }

        private boolean enter(Link l, IntArray seeds) {
            boolean added = false;
            for (int i = 0; i < seeds.size; i++) {
                added |= addSeed(l.to, seeds.get(i));
            }
            if (added) {
                enterRoom(l.to);
            }
            return added;
        }

        private void enterRoom(Room r) {
            if (!r.entered) {
                r.entered = true;
                order.add("room " + r.name());
            }
        }

        private static boolean addSeed(Room r, int cell) {
            if (r.reached[cell] && r.computedWith != null || !r.seedSet.add(cell)) {
                return false;
            }
            r.seeds.add(cell);
            return true;
        }

        /** Brings a room's reached cells up to date with its seeds and the current profile. */
        private void update(Room r, Reachability reach) {
            if (r.seeds.isEmpty()) {
                return;
            }
            if (r.computedWith != reach) {
                java.util.Arrays.fill(r.reached, false);
                r.computedSeeds = 0;
                r.computedWith = reach;
            }
            if (scratch.length < r.reached.length) {
                scratch = new int[r.reached.length];
            }
            for (int i = r.computedSeeds; i < r.seeds.size; i++) {
                int s = r.seeds.get(i);
                if (r.reached[s]) {
                    continue;
                }
                reach.distances(r.grid, r.kinds, s % r.w, s / r.w, scratch);
                for (int c = 0; c < r.reached.length; c++) {
                    if (scratch[c] >= 0) {
                        r.reached[c] = true;
                    }
                }
            }
            r.computedSeeds = r.seeds.size;
        }

        private Result result(List<Link> blocked, String goalRoom) {
            Set<String> unreachable = new LinkedHashSet<>();
            for (Room r : rooms.values()) {
                if (!r.entered) {
                    unreachable.add(r.name());
                }
            }
            for (String name : unreachable) {
                Set<String> reasons = new LinkedHashSet<>();
                for (Link l : blocked) {
                    if (l.to.name().equals(name)) {
                        for (String n : l.requires) {
                            if (!holdsName(n)) {
                                reasons.add(reason(n));
                            }
                        }
                    }
                }
                problems.add("room \"" + name + "\": " + (reasons.isEmpty() ? "no way in from the reached rooms"
                        : String.join("; ", reasons)));
            }
            for (Room r : rooms.values()) {
                if (!r.entered) {
                    continue;
                }
                for (Pickup p : r.pickups) {
                    if (!p.taken) {
                        problems.add("pickup " + String.join(", ", p.grants) + " in \"" + r.name() + "\" "
                                + p.object.label() + ": not reached");
                    }
                }
            }
            boolean finishable = goalRoom == null ? unreachable.isEmpty() : !unreachable.contains(goalRoom);
            return new Result(finishable, Collections.unmodifiableList(order), Collections.unmodifiableList(problems),
                    backtracks, Collections.unmodifiableSet(unreachable), Collections.unmodifiableSet(granted));
        }

        private boolean holdsName(String n) {
            return Requirements.isKey(n) ? keys.getOrDefault(n, 0) > 0
                    : Requirements.isAbility(n) ? abilities.contains(Requirements.bare(n)) : flags.contains(n);
        }

        private String reason(String n) {
            if (Requirements.isKey(n) && keysFound.getOrDefault(n, 0) > 0) {
                return "needs " + n + ", every one found was used (" + keysFound.get(n) + ")";
            }
            List<String> where = new ArrayList<>();
            for (Room r : rooms.values()) {
                for (Pickup p : r.pickups) {
                    if (!p.taken && p.grants.contains(n) && !where.contains(r.name())) {
                        where.add(r.name());
                    }
                }
            }
            if (where.isEmpty()) {
                return "needs " + n + ", never granted";
            }
            return "needs " + n + "; the only " + n + (where.size() == 1 ? " is in \"" + where.get(0) + "\""
                    : " are in \"" + String.join("\", \"", where) + "\"") + ", not reached";
        }

        private static int clamp(int v, int size) {
            return Math.max(0, Math.min(size - 1, v));
        }
    }
}
