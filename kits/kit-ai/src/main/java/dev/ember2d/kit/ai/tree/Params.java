package dev.ember2d.kit.ai.tree;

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
