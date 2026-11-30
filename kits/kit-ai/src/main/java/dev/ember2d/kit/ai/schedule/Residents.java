package dev.ember2d.kit.ai.schedule;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Every scheduled character, on the loaded map or not (F-038, a scene-independent service). Characters off the loaded
 * map are simulated abstractly: where one is follows from its routine and the clock, walking in straight lines at the
 * routine's {@code speed} between places, and through the maps' doors ({@code <map>/door} places) between maps.
 * {@link #spawnFor} puts the characters due on a map onto it where they should be at that minute; the
 * {@link ScheduleSystem} walks them from there and reports when one walks out of the map. Saved per character:
 * routine, entry, map and position.
 */
@PublicApi
public final class Residents {

    /** Version of the saved data. */
    public static final int SAVE_VERSION = 1;

    private static final class Resident {
        String routine;
        String home;
        String prefab;
        int entity = World.NONE;
        String spawnedOn;
        // where it walked out of the loaded map (not spawned there again during that entry)
        String leftMap;
        int leftDay = -1;
        int leftRoutine = -1;
        int leftEntry = -1;
        // a saved position, used while the saved entry still runs
        String pinMap;
        float pinX;
        float pinY;
        int pinDay = -1;
        int pinRoutine = -1;
        int pinEntry = -1;
    }

    private final ScheduleLibrary routines;
    private final Places places;
    private final ScheduleClock day;
    private final Map<String, Resident> residents = new LinkedHashMap<>();
    private final Vector2 a = new Vector2();
    private final Vector2 b = new Vector2();
    private final Vector2 c = new Vector2();
    private final Vector2 d = new Vector2();
    private final Where scratch = new Where();

    public Residents(ScheduleLibrary routines, Places places, ScheduleClock day) {
        this.routines = Objects.requireNonNull(routines, "routines");
        this.places = Objects.requireNonNull(places, "places");
        this.day = Objects.requireNonNull(day, "day");
    }

    /** Adds a character that cannot be spawned (only simulated). */
    public void add(String characterId, String routine, String homeMap) {
        add(characterId, routine, homeMap, null);
    }

    /**
     * Adds a character: its routine asset ID, home map and the prefab spawned for it (it needs a {@code Blackboard};
     * the {@code Brain} and {@link Schedule} are set here).
     */
    public void add(String characterId, String routine, String homeMap, String prefab) {
        Resident r = new Resident();
        r.routine = Objects.requireNonNull(routine, "routine");
        r.home = homeMap;
        r.prefab = prefab;
        residents.put(Objects.requireNonNull(characterId, "characterId"), r);
    }

    public List<String> characters() {
        return new ArrayList<>(residents.keySet());
    }

    /** The character's entity on the loaded map, or {@link World#NONE}. */
    public int entity(String characterId) {
        Resident r = residents.get(characterId);
        return r == null ? World.NONE : r.entity;
    }

    /**
     * Where the character is right now: map, position, routine entry and activity, computed from its routine
     * (or the saved position while the saved entry still runs).
     *
     * @throws IllegalArgumentException for an unknown character
     */
    public Where where(String characterId, Where out) {
        Resident r = residents.get(characterId);
        if (r == null) {
            throw new IllegalArgumentException("Unknown resident \"" + characterId + "\"");
        }
        RoutineSet set = routines.routine(r.routine);
        int ri = set.pick(day);
        out.routine = ri;
        out.entry = -1;
        out.activity = null;
        out.moving = false;
        if (ri < 0) {
            out.map = r.home;
            out.x = 0f;
            out.y = 0f;
            return out;
        }
        RoutineSet.Routine routine = set.routine(ri);
        float now = day.minuteOfDay();
        int i = routine.entryAt(now);
        RoutineEntry e = routine.entry(i);
        RoutineEntry prev = routine.entry((i - 1 + routine.size()) % routine.size());
        out.entry = i;
        out.activity = e.activity;
        if (r.pinMap != null && r.pinDay == day.dayIndex() && r.pinRoutine == ri && r.pinEntry == i) {
            out.map = r.pinMap;
            out.x = r.pinX;
            out.y = r.pinY;
            return out;
        }
        float minutes = now - e.at;
        if (minutes < 0f) {
            minutes += 24 * 60;
        }
        travel(prev.place, e.place, minutes / day.speed(), set.speed(), out);
        return out;
    }

    /** Fills out with the position {@code seconds} after leaving {@code from} for {@code to}. */
    private void travel(String from, String to, float seconds, float speed, Where out) {
        String mapB = places.mapOf(to);
        if (mapB == null || places.find(to, b) == null) {
            out.map = null;
            return;
        }
        String mapA = places.mapOf(from);
        if (mapA == null || places.find(from, a) == null) {
            a.set(b);
            mapA = mapB;
        }
        out.map = mapB;
        if (mapA.equals(mapB)) {
            float t = a.dst(b) / speed;
            along(a, b, t <= 0f ? 1f : seconds / t, out);
            return;
        }
        String doorA = places.door(mapA);
        String doorB = places.door(mapB);
        if (doorA == null) {
            c.set(a);
        } else {
            places.find(doorA, c);
        }
        if (doorB == null) {
            d.set(b);
        } else {
            places.find(doorB, d);
        }
        float t1 = a.dst(c) / speed;
        float t2 = d.dst(b) / speed;
        if (seconds < t1) {
            out.map = mapA;
            along(a, c, seconds / t1, out);
            out.moving = true;
        } else {
            along(d, b, t2 <= 0f ? 1f : (seconds - t1) / t2, out);
        }
    }

    private static void along(Vector2 from, Vector2 to, float k, Where out) {
        float t = Math.min(1f, Math.max(0f, k));
        out.x = from.x + (to.x - from.x) * t;
        out.y = from.y + (to.y - from.y) * t;
        out.moving = t < 1f;
    }

    /**
     * Spawns the characters who are on this map now and not spawned yet, where they should be. Call it on entering a
     * map, and now and then while on it (a second or so) so characters arrive through the door.
     *
     * @return the spawned entities
     */
    public IntArray spawnFor(String mapId, World world, PrefabLibrary prefabs) {
        IntArray out = new IntArray();
        for (Map.Entry<String, Resident> en : residents.entrySet()) {
            Resident r = en.getValue();
            if (r.prefab == null || (r.entity != World.NONE && world.isAlive(r.entity))) {
                continue;
            }
            Where w = where(en.getKey(), scratch);
            if (!mapId.equals(w.map)) {
                continue;
            }
            if (mapId.equals(r.leftMap) && r.leftDay == day.dayIndex() && r.leftRoutine == w.routine
                    && r.leftEntry == w.entry) {
                continue;   // it walked out during this entry: not back before the next one
            }
            int e = prefabs.spawn(world, r.prefab, w.x, w.y);
            Brain brain = world.has(e, Brain.class) ? world.get(e, Brain.class) : world.add(e, new Brain());
            brain.schedule = r.routine;
            Schedule s = world.has(e, Schedule.class) ? world.get(e, Schedule.class) : world.add(e, new Schedule());
            s.character = en.getKey();
            r.entity = e;
            r.spawnedOn = mapId;
            out.add(e);
        }
        return out;
    }

    /** The loaded map is going away: no character has an entity any more. */
    public void leaveMap() {
        for (Resident r : residents.values()) {
            r.entity = World.NONE;
            r.spawnedOn = null;
        }
    }

    /** Called by the {@link ScheduleSystem} when a character walked out of the loaded map. */
    void left(String characterId, int routine, int entry) {
        Resident r = residents.get(characterId);
        if (r == null) {
            return;
        }
        r.leftMap = r.spawnedOn;
        r.leftDay = day.dayIndex();
        r.leftRoutine = routine;
        r.leftEntry = entry;
        r.entity = World.NONE;
        r.spawnedOn = null;
    }

    /** Saves every character: routine, entry, map and position (from its entity when it is on the loaded map). */
    public void save(SaveData out, World world) {
        out.set("version", SAVE_VERSION);
        for (Map.Entry<String, Resident> en : residents.entrySet()) {
            Resident r = en.getValue();
            Where w = where(en.getKey(), scratch);
            SaveData c = out.child(en.getKey());
            c.set("routine", r.routine);
            c.set("day", day.dayIndex());
            c.set("routineIndex", w.routine);
            c.set("entry", w.entry);
            if (r.entity != World.NONE && world != null && world.isAlive(r.entity)
                    && world.has(r.entity, Transform.class)) {
                Vector2 p = world.get(r.entity, Transform.class).position;
                c.set("map", r.spawnedOn);
                c.set("x", p.x);
                c.set("y", p.y);
            } else if (w.map != null) {
                c.set("map", w.map);
                c.set("x", w.x);
                c.set("y", w.y);
            }
        }
    }

    /** Restores saved positions; each holds while its saved entry still runs. Unknown characters are skipped. */
    public void load(SaveData in) {
        if (in.getInt("version", 0) != SAVE_VERSION) {
            return;
        }
        for (Map.Entry<String, Resident> en : residents.entrySet()) {
            if (!in.has(en.getKey())) {
                continue;
            }
            SaveData c = in.child(en.getKey());
            Resident r = en.getValue();
            r.pinMap = c.getString("map", null);
            r.pinX = c.getFloat("x", 0f);
            r.pinY = c.getFloat("y", 0f);
            r.pinDay = c.getInt("day", -1);
            r.pinRoutine = c.getInt("routineIndex", -1);
            r.pinEntry = c.getInt("entry", -1);
        }
    }
}
