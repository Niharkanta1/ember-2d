package dev.ember2d.render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.core.PublicApi;
import java.util.Arrays;

/**
 * Uniform values by name (F-035): a material's defaults, or one sprite's overrides ({@code Sprite.params}). Up to four
 * floats each; setting a name again replaces it. Allocation-free once grown.
 */
@PublicApi
public final class MaterialParams {

    private String[] names = new String[4];
    private int[] sizes = new int[4];
    private float[] values = new float[16];
    private int count;

    public MaterialParams set(String uniform, float value) {
        return put(uniform, 1, value, 0f, 0f, 0f);
    }

    public MaterialParams set(String uniform, float x, float y) {
        return put(uniform, 2, x, y, 0f, 0f);
    }

    public MaterialParams set(String uniform, float x, float y, float z) {
        return put(uniform, 3, x, y, z, 0f);
    }

    public MaterialParams set(String uniform, float x, float y, float z, float w) {
        return put(uniform, 4, x, y, z, w);
    }

    public MaterialParams set(String uniform, Color color) {
        return put(uniform, 4, color.r, color.g, color.b, color.a);
    }

    /** Copies every value of {@code other} into this one (replacing same names). */
    public MaterialParams setAll(MaterialParams other) {
        for (int i = 0; i < other.count; i++) {
            int o = i * 4;
            put(other.names[i], other.sizes[i], other.values[o], other.values[o + 1], other.values[o + 2],
                    other.values[o + 3]);
        }
        return this;
    }

    private MaterialParams put(String uniform, int size, float x, float y, float z, float w) {
        int i = indexOf(uniform);
        if (i < 0) {
            if (count == names.length) {
                names = Arrays.copyOf(names, count * 2);
                sizes = Arrays.copyOf(sizes, count * 2);
                values = Arrays.copyOf(values, count * 8);
            }
            i = count++;
            names[i] = uniform;
        }
        sizes[i] = size;
        int o = i * 4;
        values[o] = x;
        values[o + 1] = y;
        values[o + 2] = z;
        values[o + 3] = w;
        return this;
    }

    /** The first float of a value, or {@code fallback}. */
    public float get(String uniform, float fallback) {
        int i = indexOf(uniform);
        return i < 0 ? fallback : values[i * 4];
    }

    public boolean has(String uniform) {
        return indexOf(uniform) >= 0;
    }

    public void clear() {
        count = 0;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    public int size() {
        return count;
    }

    private int indexOf(String uniform) {
        for (int i = 0; i < count; i++) {
            if (names[i].equals(uniform)) {
                return i;
            }
        }
        return -1;
    }

    /** Uploads the values the shader has; returns the first name it lacks, or null. */
    String apply(ShaderProgram shader) {
        String missing = null;
        for (int i = 0; i < count; i++) {
            String name = names[i];
            if (!shader.hasUniform(name)) {
                if (missing == null) {
                    missing = name;
                }
                continue;
            }
            int o = i * 4;
            switch (sizes[i]) {
                case 1 -> shader.setUniformf(name, values[o]);
                case 2 -> shader.setUniformf(name, values[o], values[o + 1]);
                case 3 -> shader.setUniformf(name, values[o], values[o + 1], values[o + 2]);
                default -> shader.setUniformf(name, values[o], values[o + 1], values[o + 2], values[o + 3]);
            }
        }
        return missing;
    }
}
