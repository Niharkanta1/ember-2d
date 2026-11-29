package dev.ember2d.render.post;

import com.badlogic.gdx.utils.JsonValue;

/** Built-in effects read their fields from JSON without reflection. */
interface JsonFields {

    /** Sets the field named by {@code value.name}; false if there is none. */
    boolean read(JsonValue value);

    static float[] floats(JsonValue v) {
        return v.asFloatArray();
    }
}
