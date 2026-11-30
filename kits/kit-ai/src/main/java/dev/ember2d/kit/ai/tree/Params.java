package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;

/**
 * A tree node's parameters from JSON (F-038): every field of the node other than its kind, as numbers, booleans (1 or
 * 0) or strings. Read once at load into maps, so reading them per tick allocates nothing.
 */
@PublicApi
public final class Params {

    private final ObjectFloatMap<String> numbers = new ObjectFloatMap<>();
    private final ObjectMap<String, String> strings = new ObjectMap<>();

    /** No parameters. */
    public static final Params NONE = new Params();

    /**
     * The fields of a JSON object except {@code skip}, as parameters; a field that is not a number, boolean or string
     * adds a problem at {@code path.field}.
     */
    public static Params parse(JsonValue object, java.util.Set<String> skip, String path,
            java.util.List<String> problems) {
        Params p = new Params();
        for (JsonValue f = object.child; f != null; f = f.next) {
            if (skip.contains(f.name)) {
                continue;
            }
            if (f.isNumber()) {
                p.putNumber(f.name, f.asFloat());
            } else if (f.isBoolean()) {
                p.putNumber(f.name, f.asBoolean() ? 1f : 0f);
            } else if (f.isString()) {
                p.putString(f.name, f.asString());
            } else {
                problems.add(path + "." + f.name + ": parameters must be numbers, booleans or strings");
            }
        }
        return p;
    }

    void putNumber(String name, float value) {
        numbers.put(name, value);
    }

    void putString(String name, String value) {
        strings.put(name, value);
    }

    public boolean hasNumber(String name) {
        return numbers.containsKey(name);
    }

    public boolean hasString(String name) {
        return strings.containsKey(name);
    }

    public float number(String name, float defaultValue) {
        return numbers.get(name, defaultValue);
    }

    /** A string parameter, or null. */
    public String string(String name) {
        return strings.get(name);
    }
}
