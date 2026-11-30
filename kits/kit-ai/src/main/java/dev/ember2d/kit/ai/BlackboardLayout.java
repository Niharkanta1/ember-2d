package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * The slots of a kind of agent's {@link Blackboard} (F-038), from a layout file:
 *
 * <pre>
 * {"version": 1,
 *  "slots": {"health": "float", "ammo": "int", "crouched": "bool", "threat": "entity", "cover_point": "point"},
 *  "aliases": {"see_target": "threat"}}
 * </pre>
 *
 * Slot types are {@code float}, {@code int}, {@code bool}, {@code entity} and {@code point}. {@code aliases} give a
 * slot a second name, so a built-in sense that writes {@code see_target} fills the game's {@code threat}. Immutable
 * and shared by every agent with the layout. A key is an int that encodes the slot's type and place; look it up once
 * with {@link #key(String)} and keep it.
 */
@PublicApi
public final class BlackboardLayout {

    /** {@link #key(String)} for a name the layout does not have. */
    public static final int NO_KEY = -1;
    private static final int TYPE_SHIFT = 24;
    private static final int INDEX_MASK = (1 << TYPE_SHIFT) - 1;
    private static final SlotType[] TYPES = SlotType.values();   // values() copies; this runs per tick

    private final String id;
    private final ObjectIntMap<String> keys = new ObjectIntMap<>();
    private final String[] names;
    private final int[] slotKeys;
    private final int floatCount;
    private final int intCount;

    private BlackboardLayout(String id, List<String> names, List<SlotType> types, List<String[]> aliases) {
        this.id = id;
        this.names = names.toArray(new String[0]);
        slotKeys = new int[names.size()];
        int floats = 0;
        int ints = 0;
        for (int i = 0; i < names.size(); i++) {
            SlotType t = types.get(i);
            int index;
            if (t == SlotType.FLOAT || t == SlotType.POINT) {
                index = floats;
                floats += t == SlotType.POINT ? 2 : 1;
            } else {
                index = ints++;
            }
            slotKeys[i] = (t.ordinal() << TYPE_SHIFT) | index;
            keys.put(names.get(i), slotKeys[i]);
        }
        for (String[] alias : aliases) {
            keys.put(alias[0], keys.get(alias[1], NO_KEY));
        }
        floatCount = floats;
        intCount = ints;
    }

    /** The layout's asset ID (for messages). */
    public String id() {
        return id;
    }

    /** The key of a slot or alias, or {@link #NO_KEY}. */
    public int key(String name) {
        return keys.get(name, NO_KEY);
    }

    /** The type a key stands for. */
    public static SlotType type(int key) {
        return TYPES[key >>> TYPE_SHIFT];
    }

    static int index(int key) {
        return key & INDEX_MASK;
    }

    static boolean is(int key, SlotType type) {
        return key != NO_KEY && (key >>> TYPE_SHIFT) == type.ordinal();
    }

    /** Number of slots (aliases not counted). */
    public int size() {
        return names.length;
    }

    public String name(int slot) {
        return names[slot];
    }

    /** The key of slot number {@code slot} (0 to {@link #size()} - 1), for debuggers. */
    public int slotKey(int slot) {
        return slotKeys[slot];
    }

    int floatCount() {
        return floatCount;
    }

    int intCount() {
        return intCount;
    }

    /**
     * Parses and validates a layout.
     *
     * @param id   the asset ID
     * @param file named in error messages
     * @throws AiDataException listing every problem with its JSON path
     */
    public static BlackboardLayout parse(JsonValue json, String id, String file) {
        if (json == null || !json.isObject()) {
            throw new AiDataException(file, List.of("the file must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        List<String> names = new ArrayList<>();
        List<SlotType> types = new ArrayList<>();
        JsonValue slots = json.get("slots");
        if (slots == null || !slots.isObject()) {
            problems.add("slots: must be an object of slot name to type (float, int, bool, entity, point)");
        } else {
            for (JsonValue s = slots.child; s != null; s = s.next) {
                SlotType t = s.isString() ? SlotType.parse(s.asString()) : null;
                if (t == null) {
                    problems.add("slots." + s.name + ": must be float, int, bool, entity or point");
                } else if (names.contains(s.name)) {
                    problems.add("slots." + s.name + ": is declared twice");
                } else {
                    names.add(s.name);
                    types.add(t);
                }
            }
        }
        List<String[]> aliases = new ArrayList<>();
        JsonValue aliasJson = json.get("aliases");
        if (aliasJson != null) {
            if (!aliasJson.isObject()) {
                problems.add("aliases: must be an object of alias to slot name");
            } else {
                for (JsonValue a = aliasJson.child; a != null; a = a.next) {
                    if (!a.isString() || !names.contains(a.asString())) {
                        problems.add("aliases." + a.name + ": must name a slot of this layout");
                    } else if (names.contains(a.name)) {
                        problems.add("aliases." + a.name + ": is already a slot");
                    } else {
                        aliases.add(new String[] {a.name, a.asString()});
                    }
                }
            }
        }
        if (names.size() > (1 << TYPE_SHIFT) / 2) {
            problems.add("slots: too many");
        }
        if (!problems.isEmpty()) {
            throw new AiDataException(file, problems);
        }
        return new BlackboardLayout(id, names, types, aliases);
    }

    @Override
    public String toString() {
        return "BlackboardLayout[" + id + ", " + names.length + " slots]";
    }
}
