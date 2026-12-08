package dev.ember2d.editor.scene;

import com.badlogic.gdx.utils.JsonValue;

/** Numbers as the scene file writes them: whole numbers without a fraction ({@code 2}, not {@code 2.0}). */
public final class JsonNumbers {

    private JsonNumbers() {
    }

    public static JsonValue value(float value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9f) {
            return new JsonValue((long) value);
        }
        return new JsonValue((double) value, Float.toString(value));
    }

    public static String text(float value) {
        return value == Math.rint(value) && Math.abs(value) < 1e9f ? Long.toString((long) value)
                : Float.toString(value);
    }
}
