package dev.ember2d.kit.procgen.graph.internal;

import com.badlogic.gdx.utils.JsonValue;
import java.util.List;
import java.util.function.Function;

/**
 * JSON helpers for level graphs (F-072): deep copies, and parameter references {@code {"$": "<name>"}} (one whole
 * value each, also inside lists and nested objects; no expressions).
 */
public final class ParamRefs {

    /** The reference key. */
    public static final String KEY = "$";

    private ParamRefs() {
    }

    /** The parameter a value refers to, or null when it is not a reference. */
    public static String reference(JsonValue v) {
        if (v != null && v.isObject() && v.child != null && v.child.next == null && KEY.equals(v.child.name)
                && v.child.isString()) {
            return v.child.asString();
        }
        return null;
    }

    /** Whether a value is an object with a {@code "$"} field that is not a valid reference. */
    public static boolean badReference(JsonValue v) {
        return v != null && v.isObject() && v.has(KEY) && reference(v) == null;
    }

    /** Adds the names of every reference in a value (depth first, file order), and "" for each malformed one. */
    public static void collect(JsonValue v, List<String> out) {
        String ref = reference(v);
        if (ref != null) {
            out.add(ref);
            return;
        }
        if (badReference(v)) {
            out.add("");
            return;
        }
        if (v.isObject() || v.isArray()) {
            for (JsonValue c = v.child; c != null; c = c.next) {
                collect(c, out);
            }
        }
    }

    /** A deep copy. */
    public static JsonValue copy(JsonValue v) {
        return resolve(v, null);
    }

    /**
     * A deep copy with every reference replaced by {@code lookup.apply(name)} (a fresh value); with a null lookup
     * references are copied as they are.
     */
    public static JsonValue resolve(JsonValue v, Function<String, JsonValue> lookup) {
        String ref = lookup == null ? null : reference(v);
        if (ref != null) {
            return lookup.apply(ref);
        }
        JsonValue out;
        switch (v.type()) {
            case object:
            case array:
                out = new JsonValue(v.type());
                for (JsonValue c = v.child; c != null; c = c.next) {
                    JsonValue cc = resolve(c, lookup);
                    if (v.isObject()) {
                        out.addChild(c.name, cc);
                    } else {
                        out.addChild(cc);
                    }
                }
                return out;
            case stringValue:
                return new JsonValue(v.asString());
            case doubleValue:
                return new JsonValue(v.asDouble(), v.asString());
            case longValue:
                return new JsonValue(v.asLong(), v.asString());
            case booleanValue:
                return new JsonValue(v.asBoolean());
            default:
                return new JsonValue(JsonValue.ValueType.nullValue);
        }
    }
}
