package dev.ember2d.editor.material;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.render.MaterialParams;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * A {@code *.material.json} (F-035) as the editor edits it (F-059): the fragment and vertex shader IDs, the uniforms
 * in file order and the textures. Keys the runtime does not read are kept and written back. Edits return a new
 * document; {@link #toJson} gives the original text back while the document equals what was read.
 */
public final class MaterialDocument {

    private final String fragment;
    private final String vertex;
    private final Map<String, Uniform> uniforms;
    private final Map<String, String> textures;
    private final Map<String, String> extra;   // unknown keys: name -> JSON text
    private final String original;
    private final MaterialDocument read;

    private MaterialDocument(String fragment, String vertex, Map<String, Uniform> uniforms,
            Map<String, String> textures, Map<String, String> extra, String original, MaterialDocument read) {
        this.fragment = fragment;
        this.vertex = vertex;
        this.uniforms = Collections.unmodifiableMap(new LinkedHashMap<>(uniforms));
        this.textures = Collections.unmodifiableMap(new LinkedHashMap<>(textures));
        this.extra = Collections.unmodifiableMap(new LinkedHashMap<>(extra));
        this.original = original;
        this.read = read == null ? this : read;
    }

    /** A new material with a fragment shader and no uniforms. */
    public static MaterialDocument create(String fragment) {
        return new MaterialDocument(Objects.requireNonNull(fragment, "fragment"), null, Map.of(), Map.of(), Map.of(),
                null, null);
    }

    /** Reads a material; {@code source} names it in errors. */
    public static MaterialDocument parse(String json, String source) throws IOException {
        JsonValue root;
        try {
            root = new JsonReader().parse(json);
        } catch (SerializationException e) {
            throw new IOException(source + ": not valid JSON (" + e.getMessage() + ")", e);
        }
        if (root == null || !root.isObject()) {
            throw new IOException(source + ": a material is a JSON object");
        }
        String fragment = null;
        String vertex = null;
        Map<String, Uniform> uniforms = new LinkedHashMap<>();
        Map<String, String> textures = new LinkedHashMap<>();
        Map<String, String> extra = new LinkedHashMap<>();
        for (JsonValue e = root.child; e != null; e = e.next) {
            switch (e.name) {
                case "fragment" -> fragment = string(e, source);
                case "vertex" -> vertex = e.isNull() ? null : string(e, source);
                case "uniforms" -> {
                    if (!e.isObject()) {
                        throw new IOException(source + ": \"uniforms\" is an object");
                    }
                    for (JsonValue u = e.child; u != null; u = u.next) {
                        uniforms.put(u.name, uniform(u, source));
                    }
                }
                case "textures" -> {
                    if (!e.isObject()) {
                        throw new IOException(source + ": \"textures\" is an object");
                    }
                    for (JsonValue t = e.child; t != null; t = t.next) {
                        textures.put(t.name, string(t, source));
                    }
                }
                default -> extra.put(e.name, e.toJson(JsonWriter.OutputType.json));
            }
        }
        return new MaterialDocument(fragment, vertex, uniforms, textures, extra, json, null);
    }

    public static MaterialDocument load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    private static String string(JsonValue v, String source) throws IOException {
        if (!v.isString()) {
            throw new IOException(source + ": \"" + v.name + "\" is a string");
        }
        return v.asString();
    }

    private static Uniform uniform(JsonValue u, String source) throws IOException {
        if (u.isNumber()) {
            return Uniform.of(u.asFloat());
        }
        if (u.isString() && u.asString().startsWith("#")) {
            try {
                Color c = Color.valueOf(u.asString());
                return Uniform.color(c.r, c.g, c.b, c.a);
            } catch (RuntimeException e) {
                throw new IOException(source + ": uniform \"" + u.name + "\" is not a colour: " + u.asString(), e);
            }
        }
        if (u.isArray() && u.size >= 1 && u.size <= 4) {
            float[] values = new float[u.size];
            int i = 0;
            for (JsonValue v = u.child; v != null; v = v.next) {
                if (!v.isNumber()) {
                    throw new IOException(source + ": uniform \"" + u.name + "\" has a value that is not a number");
                }
                values[i++] = v.asFloat();
            }
            return Uniform.of(values);
        }
        throw new IOException(source + ": uniform \"" + u.name + "\" is a number, 1 to 4 numbers or \"#rrggbbaa\"");
    }

    // ---- reading ----

    /** The fragment shader's asset ID, or null when the file has none (the runtime refuses that). */
    public String fragment() {
        return fragment;
    }

    /** The vertex shader's asset ID, or null for the built-in one. */
    public String vertex() {
        return vertex;
    }

    public Map<String, Uniform> uniforms() {
        return uniforms;
    }

    public Map<String, String> textures() {
        return textures;
    }

    // ---- edits ----

    public MaterialDocument withFragment(String id) {
        return new MaterialDocument(id, vertex, uniforms, textures, extra, original, read);
    }

    public MaterialDocument withVertex(String id) {
        return new MaterialDocument(fragment, id == null || id.isBlank() ? null : id, uniforms, textures, extra,
                original, read);
    }

    public MaterialDocument withUniform(String name, Uniform u) {
        Map<String, Uniform> next = new LinkedHashMap<>(uniforms);
        next.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(u, "uniform"));
        return new MaterialDocument(fragment, vertex, next, textures, extra, original, read);
    }

    public MaterialDocument withoutUniform(String name) {
        Map<String, Uniform> next = new LinkedHashMap<>(uniforms);
        next.remove(name);
        return new MaterialDocument(fragment, vertex, next, textures, extra, original, read);
    }

    /** Sets a texture uniform; null removes it. */
    public MaterialDocument withTexture(String uniform, String textureId) {
        Map<String, String> next = new LinkedHashMap<>(textures);
        if (textureId == null || textureId.isBlank()) {
            next.remove(uniform);
        } else {
            next.put(uniform, textureId);
        }
        return new MaterialDocument(fragment, vertex, uniforms, next, extra, original, read);
    }

    // ---- output ----

    /** The uniforms as runtime values, for the preview. */
    public MaterialParams toParams() {
        MaterialParams params = new MaterialParams();
        for (Map.Entry<String, Uniform> e : uniforms.entrySet()) {
            float[] v = e.getValue().values();
            switch (v.length) {
                case 1 -> params.set(e.getKey(), v[0]);
                case 2 -> params.set(e.getKey(), v[0], v[1]);
                case 3 -> params.set(e.getKey(), v[0], v[1], v[2]);
                default -> params.set(e.getKey(), v[0], v[1], v[2], v[3]);
            }
        }
        return params;
    }

    /** Whether this has the same content as {@code other} (the text it came from does not count). */
    public boolean sameContent(MaterialDocument other) {
        return other != null && Objects.equals(fragment, other.fragment) && Objects.equals(vertex, other.vertex)
                && uniforms.equals(other.uniforms) && textures.equals(other.textures) && extra.equals(other.extra);
    }

    /** The file text: the original while unchanged, else 2-space JSON in the order fragment, vertex, uniforms, textures. */
    public String toJson() {
        if (original != null && sameContent(read)) {
            return original;
        }
        StringBuilder out = new StringBuilder("{\n");
        boolean first = true;
        if (fragment != null) {
            first = field(out, first, "fragment", quote(fragment));
        }
        if (vertex != null) {
            first = field(out, first, "vertex", quote(vertex));
        }
        StringBuilder u = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Uniform> e : uniforms.entrySet()) {
            u.append(i++ == 0 ? "\n" : ",\n").append("    ").append(quote(e.getKey())).append(": ")
                    .append(value(e.getValue()));
        }
        u.append(uniforms.isEmpty() ? "}" : "\n  }");
        first = field(out, first, "uniforms", u.toString());
        StringBuilder t = new StringBuilder("{");
        i = 0;
        for (Map.Entry<String, String> e : textures.entrySet()) {
            t.append(i++ == 0 ? "\n" : ",\n").append("    ").append(quote(e.getKey())).append(": ")
                    .append(quote(e.getValue()));
        }
        t.append(textures.isEmpty() ? "}" : "\n  }");
        first = field(out, first, "textures", t.toString());
        for (Map.Entry<String, String> e : extra.entrySet()) {
            first = field(out, first, e.getKey(), e.getValue());
        }
        return out.append("\n}\n").toString();
    }

    /** Writes the file atomically (a temporary file, then a move). */
    public void save(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, toJson(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static boolean field(StringBuilder out, boolean first, String name, String json) {
        out.append(first ? "" : ",\n").append("  ").append(quote(name)).append(": ").append(json);
        return false;
    }

    private static String value(Uniform u) {
        float[] v = u.values();
        if (u.hexColor()) {
            return quote("#" + hex(v[0]) + hex(v[1]) + hex(v[2]) + hex(v[3]));
        }
        if (v.length == 1) {
            return number(v[0]);
        }
        StringBuilder s = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            s.append(i == 0 ? "" : ", ").append(number(v[i]));
        }
        return s.append(']').toString();
    }

    private static String hex(float c) {
        return String.format(Locale.ROOT, "%02x", Math.round(Math.max(0f, Math.min(1f, c)) * 255f));
    }

    static String number(float f) {
        if (f == Math.rint(f) && Math.abs(f) < 1e7f) {
            return Integer.toString((int) f);
        }
        return Float.toString(f);
    }

    private static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
