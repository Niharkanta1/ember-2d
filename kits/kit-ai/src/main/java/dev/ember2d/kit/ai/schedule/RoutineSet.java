package dev.ember2d.kit.ai.schedule;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Condition;
import dev.ember2d.kit.ai.tree.Params;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A character's routines (F-038), from JSON ({@code ai/<id>.routine.json}):
 *
 * <pre>
 * {"version": 1, "character": "robin", "home": "town", "speed": 2,
 *  "routines": [
 *    {"when": {"festival": "spring_market"}, "entries": [ ... ]},
 *    {"when": {"weather": ["rain", "storm"]}, "entries": [ ... ]},
 *    {"when": {"weekday": "sun"},            "entries": [ ... ]},
 *    {"when": "default", "entries": [
 *       {"at": "06:00", "do": "sleep", "place": "robin_house/bed"},
 *       {"at": "09:00", "do": "work",  "place": "shop/counter", "anim": "sweep"},
 *       {"at": "17:00", "do": "walk",  "place": "town/square", "tree": "ai/wander", "radius": 3}]}],
 *  "interrupts": [{"when": {"condition": "check", "slot": "talk", "is": true}, "tree": "ai/talk"}]}
 * </pre>
 *
 * <ul>
 *   <li>Routines are listed in priority order: the first whose {@code when} holds today is followed ({@code "default"}
 *       always holds). A {@code when} object needs all of its fields: {@code festival} (a special day of the F-039
 *       calendar), {@code weather}, {@code season} and {@code weekday} (a name or a list of names), {@code flag} (a
 *       world flag that is true) and {@code notFlag}.</li>
 *   <li>Entries are in time order ({@code "HH:MM"}); each lasts until the next, and the last one runs past midnight
 *       to the first. {@code do} names the activity, {@code place} where (a {@link Places} ID), {@code tree} the
 *       behaviour tree run there (none: the character stands, playing {@code anim} if given), {@code radius} the
 *       area the tree may use.</li>
 *   <li>{@code speed}: walking speed in world units per second, for off-screen travel times (default 2).</li>
 *   <li>{@code interrupts}: conditions checked at every think; the first that holds suspends the routine and runs its
 *       tree until the tree ends, then the routine resumes where the day is.</li>
 * </ul>
 */
@PublicApi
public final class RoutineSet {

    // lists, not sets: their order shows in error messages
    private static final List<String> FIELDS = List.of("version", "character", "home", "speed", "routines",
            "interrupts");
    private static final List<String> WHEN = List.of("festival", "weather", "season", "weekday", "flag", "notFlag");
    private static final List<String> ENTRY = List.of("at", "do", "place", "tree", "anim", "radius");

    /** One routine: its condition and entries. */
    public static final class Routine {
        String festival;
        String[] weather;
        String[] season;
        String[] weekday;
        String flag;
        String notFlag;
        boolean always;
        final List<RoutineEntry> entries = new ArrayList<>();

        public int size() {
            return entries.size();
        }

        public RoutineEntry entry(int i) {
            return entries.get(i);
        }

        boolean holds(ScheduleClock day) {
            if (always) {
                return true;
            }
            return (festival == null || day.festival(festival))
                    && (weather == null || in(day.weather(), weather))
                    && (season == null || in(day.season(), season))
                    && (weekday == null || in(day.weekday(), weekday))
                    && (flag == null || day.flag(flag))
                    && (notFlag == null || !day.flag(notFlag));
        }

        /** The entry running at a minute of the day (the last one before it, wrapping past midnight). */
        public int entryAt(float minuteOfDay) {
            int found = entries.size() - 1;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).at <= minuteOfDay) {
                    found = i;
                }
            }
            return found;
        }

        private static boolean in(String value, String[] names) {
            if (value == null) {
                return false;
            }
            for (String n : names) {
                if (n.equals(value)) {
                    return true;
                }
            }
            return false;
        }
    }

    final String id;
    final String character;
    final String home;
    final float speed;
    final Routine[] routines;
    final Condition[] interruptWhen;
    final Params[] interruptParams;
    final String[] interruptTrees;

    private RoutineSet(String id, String character, String home, float speed, Routine[] routines,
            Condition[] interruptWhen, Params[] interruptParams, String[] interruptTrees) {
        this.id = id;
        this.character = character;
        this.home = home;
        this.speed = speed;
        this.routines = routines;
        this.interruptWhen = interruptWhen;
        this.interruptParams = interruptParams;
        this.interruptTrees = interruptTrees;
    }

    public String id() {
        return id;
    }

    public String character() {
        return character;
    }

    /** The home map's ID, or null. */
    public String home() {
        return home;
    }

    /** Walking speed for off-screen travel, world units per second. */
    public float speed() {
        return speed;
    }

    public int routineCount() {
        return routines.length;
    }

    public Routine routine(int i) {
        return routines[i];
    }

    /** The routine followed today: the first whose condition holds, or -1 when none does. */
    public int pick(ScheduleClock day) {
        for (int i = 0; i < routines.length; i++) {
            if (routines[i].holds(day)) {
                return i;
            }
        }
        return -1;
    }

    /** Every place the entries name, for checking them against the {@link Places}. */
    public List<String> places() {
        List<String> out = new ArrayList<>();
        for (Routine r : routines) {
            for (RoutineEntry e : r.entries) {
                if (!out.contains(e.place)) {
                    out.add(e.place);
                }
            }
        }
        return out;
    }

    /**
     * Parses a routine file.
     *
     * @param conditions the registry of interrupt conditions (and trees' actions)
     * @throws AiDataException listing every problem with its JSON path
     */
    public static RoutineSet parse(JsonValue json, String id, String file, ActionRegistry conditions) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new AiDataException(file, List.of("must hold a JSON object"));
        }
        for (JsonValue f = json.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(f.name + ": unknown field (fields: " + FIELDS + ")");
            }
        }
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        String character = json.getString("character", null);
        if (character == null || character.isBlank()) {
            problems.add("character: required, the character's ID");
        }
        float speed = json.getFloat("speed", 2f);
        if (speed <= 0f) {
            problems.add("speed: must be > 0");
        }
        List<Routine> routines = new ArrayList<>();
        JsonValue list = json.get("routines");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add("routines: must be a non-empty array");
        } else {
            int i = 0;
            for (JsonValue r = list.child; r != null; r = r.next, i++) {
                routines.add(routine(r, "routines[" + i + "]", problems));
            }
        }
        List<Condition> when = new ArrayList<>();
        List<Params> params = new ArrayList<>();
        List<String> trees = new ArrayList<>();
        JsonValue interrupts = json.get("interrupts");
        if (interrupts != null) {
            int i = 0;
            for (JsonValue it = interrupts.child; it != null; it = it.next, i++) {
                String path = "interrupts[" + i + "]";
                JsonValue w = it.get("when");
                String cname = w != null && w.isObject() ? w.getString("condition", null) : null;
                Condition c = cname == null ? null : conditions.newCondition(cname);
                String tree = it.getString("tree", null);
                if (c == null) {
                    problems.add(path + ".when: must be {\"condition\": name, ...parameters} with a known condition; "
                            + "conditions: " + conditions.conditionNames());
                    continue;
                }
                if (tree == null) {
                    problems.add(path + ".tree: required, the tree run while the routine waits");
                    continue;
                }
                Params p = Params.parse(w, Set.of("condition"), path + ".when", problems);
                List<String> found = new ArrayList<>();
                c.validate(p, found);
                for (String s : found) {
                    problems.add(path + ".when: " + s);
                }
                when.add(c);
                params.add(p);
                trees.add(tree);
            }
        }
        if (!problems.isEmpty()) {
            throw new AiDataException(file, problems);
        }
        return new RoutineSet(id, character, json.getString("home", null), speed, routines.toArray(new Routine[0]),
                when.toArray(new Condition[0]), params.toArray(new Params[0]), trees.toArray(new String[0]));
    }

    private static Routine routine(JsonValue r, String path, List<String> problems) {
        Routine out = new Routine();
        JsonValue when = r.get("when");
        if (when == null) {
            problems.add(path + ".when: required, \"default\" or an object of conditions");
        } else if (when.isString()) {
            if (!when.asString().equals("default")) {
                problems.add(path + ".when: the only word allowed is \"default\"");
            }
            out.always = true;
        } else if (when.isObject()) {
            for (JsonValue f = when.child; f != null; f = f.next) {
                if (!WHEN.contains(f.name)) {
                    problems.add(path + ".when." + f.name + ": unknown condition (conditions: " + WHEN + ")");
                }
            }
            out.festival = when.getString("festival", null);
            out.weather = names(when.get("weather"), path + ".when.weather", problems);
            out.season = names(when.get("season"), path + ".when.season", problems);
            out.weekday = names(when.get("weekday"), path + ".when.weekday", problems);
            out.flag = when.getString("flag", null);
            out.notFlag = when.getString("notFlag", null);
        } else {
            problems.add(path + ".when: \"default\" or an object of conditions");
        }
        JsonValue entries = r.get("entries");
        if (entries == null || !entries.isArray() || entries.size == 0) {
            problems.add(path + ".entries: must be a non-empty array");
            return out;
        }
        int i = 0;
        float last = -1f;
        for (JsonValue e = entries.child; e != null; e = e.next, i++) {
            String here = path + ".entries[" + i + "]";
            for (JsonValue f = e.child; f != null; f = f.next) {
                if (!ENTRY.contains(f.name)) {
                    problems.add(here + "." + f.name + ": unknown field (fields: " + ENTRY + ")");
                }
            }
            float at = time(e.getString("at", null));
            if (at < 0f) {
                problems.add(here + ".at: must be a time \"HH:MM\" (00:00 to 23:59)");
            } else if (at <= last) {
                problems.add(here + ".at: times must be in order (" + e.getString("at") + " is not after the entry "
                        + "before)");
            }
            last = Math.max(last, at);
            String activity = e.getString("do", null);
            String place = e.getString("place", null);
            if (activity == null || activity.isBlank()) {
                problems.add(here + ".do: required, the activity's name");
            }
            if (place == null || place.isBlank()) {
                problems.add(here + ".place: required, a place ID");
            }
            out.entries.add(new RoutineEntry(at, activity, place, e.getString("tree", null), e.getString("anim", null),
                    e.getFloat("radius", 0f)));
        }
        return out;
    }

    private static String[] names(JsonValue v, String path, List<String> problems) {
        if (v == null) {
            return null;
        }
        if (v.isString()) {
            return new String[] {v.asString()};
        }
        if (v.isArray() && v.size > 0) {
            String[] out = new String[v.size];
            int i = 0;
            for (JsonValue c = v.child; c != null; c = c.next) {
                out[i++] = c.asString();
            }
            return out;
        }
        problems.add(path + ": a name or a non-empty list of names");
        return null;
    }

    /** Minutes of the day for "HH:MM", or -1. */
    static float time(String text) {
        if (text == null || !text.matches("\\d{1,2}:\\d{2}")) {
            return -1f;
        }
        int colon = text.indexOf(':');
        int h = Integer.parseInt(text.substring(0, colon));
        int m = Integer.parseInt(text.substring(colon + 1));
        return h < 24 && m < 60 ? h * 60 + m : -1f;
    }
}
