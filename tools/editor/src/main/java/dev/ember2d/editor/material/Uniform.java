package dev.ember2d.editor.material;

import java.util.Arrays;
import java.util.Objects;

/**
 * One uniform value of a material (F-059). {@code hexColor}: it was read (and is written) as {@code "#rrggbbaa"}.
 */
public record Uniform(UniformKind kind, float[] values, boolean hexColor) {

    public Uniform {
        Objects.requireNonNull(kind, "kind");
        values = values.clone();
        if (values.length != kind.size()) {
            throw new IllegalArgumentException(kind + " needs " + kind.size() + " values, not " + values.length);
        }
        if (hexColor && kind != UniformKind.COLOR) {
            throw new IllegalArgumentException("Only a COLOR is written as #rrggbbaa");
        }
    }

    public static Uniform of(float... values) {
        return new Uniform(UniformKind.ofSize(values.length), values, false);
    }

    public static Uniform color(float r, float g, float b, float a) {
        return new Uniform(UniformKind.COLOR, new float[] {r, g, b, a}, true);
    }

    @Override
    public float[] values() {
        return values.clone();
    }

    /** The same kind with other values. */
    public Uniform with(float... next) {
        return new Uniform(kind, next, hexColor);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Uniform u && u.kind == kind && u.hexColor == hexColor && Arrays.equals(u.values, values);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, hexColor, Arrays.hashCode(values));
    }

    @Override
    public String toString() {
        return kind + Arrays.toString(values);
    }
}
