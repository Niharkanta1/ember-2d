package dev.ember2d.editor.prefab;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.scene.TypedFieldEditor;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One prefab file (F-053), immutable: its manifest ID (the path under {@code prefabs/} without {@code .json}), its
 * data {@code version} and its components in file order, each payload kept as compact JSON text. The file format is
 * the runtime's ({@code PrefabLibrary}, F-010): a root with only {@code version} and {@code components}.
 */
public record PrefabDocument(String id, int version, Map<String, String> components) {

    public PrefabDocument {
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Prefab ID must not be blank.");
        }
        if (version < 1) {
            throw new IllegalArgumentException("Prefab version must be 1 or more (was " + version + ").");
        }
        Map<String, String> copied = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : Objects.requireNonNull(components, "components").entrySet()) {
            String type = Objects.requireNonNull(e.getKey(), "component type").trim();
            if (type.isEmpty()) {
                throw new IllegalArgumentException("Component type must not be blank.");
            }
            copied.put(type, payload(e.getValue(), type));
        }
        components = Collections.unmodifiableMap(copied);
    }

    /** A new prefab with no components. */
    public static PrefabDocument empty(String id, int version) {
        return new PrefabDocument(id, version, Map.of());
    }

    public PrefabDocument withId(String newId) {
        return new PrefabDocument(newId, version, components);
    }

    /** Adds the component with an empty payload ({@code {}}), so every field has its default. */
    public PrefabDocument addComponent(String type) {
        String name = Objects.requireNonNull(type, "type").trim();
        if (components.containsKey(name)) {
            throw new IllegalArgumentException("The prefab already has component " + name + ".");
        }
        Map<String, String> updated = new LinkedHashMap<>(components);
        updated.put(name, "{}");
        return new PrefabDocument(id, version, updated);
    }

    public PrefabDocument updateComponent(String type, String payloadJson) {
        if (!components.containsKey(type)) {
            throw new IllegalArgumentException("The prefab does not have component " + type + ".");
        }
        Map<String, String> updated = new LinkedHashMap<>(components);
        updated.put(type, payloadJson);
        return new PrefabDocument(id, version, updated);
    }

    public PrefabDocument removeComponent(String type) {
        if (!components.containsKey(type)) {
            throw new IllegalArgumentException("The prefab does not have component " + type + ".");
        }
        Map<String, String> updated = new LinkedHashMap<>(components);
        updated.remove(type);
        return new PrefabDocument(id, version, updated);
    }

    /** The file text: {@code version}, then {@code components}, with the given line ending and a final newline. */
    public String toJson(String newline) {
        JsonTree.Node root = JsonTree.Node.object();
        root.put("version", JsonTree.Node.number(version));
        JsonTree.Node list = JsonTree.Node.object();
        for (Map.Entry<String, String> e : components.entrySet()) {
            try {
                list.put(e.getKey(), JsonTree.parse(e.getValue(), e.getKey()));
            } catch (IOException ex) {
                throw new IllegalStateException("Component " + e.getKey() + " holds invalid JSON", ex);
            }
        }
        root.put("components", list);
        String text = JsonTree.write(root);
        return "\n".equals(newline) ? text : text.replace("\n", newline);
    }

    /**
     * Reads a prefab file with the runtime's rules: a JSON object with only {@code version} (a whole number of at
     * least 1) and {@code components} (an object of component name to an object of field values).
     *
     * @throws IOException naming {@code source} and the broken rule
     */
    public static PrefabDocument parse(String id, String text, String source) throws IOException {
        JsonValue root;
        try {
            root = new JsonReader().parse(text);
        } catch (SerializationException e) {
            throw new IOException(source + ": invalid JSON: " + e.getMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new IOException(source + ": must be a JSON object");
        }
        for (JsonValue field = root.child; field != null; field = field.next) {
            if (!field.name.equals("version") && !field.name.equals("components")) {
                throw new IOException(source + ": unknown field \"" + field.name + "\" (expected version, components)");
            }
        }
        JsonValue v = root.get("version");
        if (v == null || !v.isLong() || v.asLong() < 1 || v.asLong() > Integer.MAX_VALUE) {
            throw new IOException(source + ": \"version\" is required (a whole number of 1 or more)");
        }
        JsonValue comps = root.get("components");
        if (comps == null || !comps.isObject()) {
            throw new IOException(source + ": \"components\" must be an object of component name to field values");
        }
        Map<String, String> components = new LinkedHashMap<>();
        for (JsonValue c = comps.child; c != null; c = c.next) {
            if (!c.isObject()) {
                throw new IOException(source + ": " + c.name + ": must be an object of field values");
            }
            if (components.put(c.name, TypedFieldEditor.json(c)) != null) {
                throw new IOException(source + ": component " + c.name + " is listed twice");
            }
        }
        return new PrefabDocument(id, v.asInt(), components);
    }

    /** A payload as compact JSON text. */
    private static String payload(String json, String type) {
        if (json == null) {
            throw new IllegalArgumentException(type + ": component data must not be null.");
        }
        JsonValue value;
        try {
            value = new JsonReader().parse(json);
        } catch (SerializationException e) {
            throw new IllegalArgumentException(type + ": invalid JSON: " + e.getMessage(), e);
        }
        if (value == null || !value.isObject()) {
            throw new IllegalArgumentException(type + ": component data must be a JSON object.");
        }
        return TypedFieldEditor.json(value);
    }
}
