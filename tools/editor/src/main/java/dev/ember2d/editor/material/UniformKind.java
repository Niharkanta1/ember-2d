package dev.ember2d.editor.material;

import java.util.Locale;

/** What a material uniform holds, and so which widget edits it (F-059). */
public enum UniformKind {
    FLOAT, VEC2, VEC3, VEC4, COLOR;

    /** The kind for a number of values (1 to 4). */
    public static UniformKind ofSize(int size) {
        return switch (size) {
            case 1 -> FLOAT;
            case 2 -> VEC2;
            case 3 -> VEC3;
            case 4 -> VEC4;
            default -> throw new IllegalArgumentException("A uniform has 1 to 4 values, not " + size);
        };
    }

    public int size() {
        return switch (this) {
            case FLOAT -> 1;
            case VEC2 -> 2;
            case VEC3 -> 3;
            case VEC4, COLOR -> 4;
        };
    }

    /**
     * Whether a uniform is shown with a colour picker (decision 3A): a {@code "#…"} value always; four numbers when
     * the shader declares a {@code vec4} whose name says colour or tint.
     */
    public static boolean showsAsColor(String name, Uniform u, String glslType) {
        if (u.kind() == COLOR) {
            return true;
        }
        if (u.kind() != VEC4) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return (glslType == null || glslType.equals("vec4")) && (n.contains("color") || n.contains("colour")
                || n.contains("tint"));
    }

    /** The kind a new uniform of this GLSL type gets, or null for types a material cannot set. */
    public static UniformKind forGlsl(String type) {
        return switch (type) {
            case "float" -> FLOAT;
            case "vec2" -> VEC2;
            case "vec3" -> VEC3;
            case "vec4" -> VEC4;
            default -> null;
        };
    }
}
