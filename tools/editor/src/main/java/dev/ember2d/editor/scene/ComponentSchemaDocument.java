package dev.ember2d.editor.scene;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.project.ProjectInspector;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A game's component schema (F-049), written by {@code :demos:<game>:core:componentSchema}: every registered
 * component with its fields' kinds, enum values and defaults, plus each prefab's component payloads. Read-only.
 */
public final class ComponentSchemaDocument {

    static final int VERSION = 1;
    static final String UNSUPPORTED = "UNSUPPORTED";

    /** One field. {@code defaultJson} is JSON text ({@code "null"} when there is none); {@code type} only for UNSUPPORTED. */
    public record FieldSchema(String name, String kind, List<String> values, String defaultJson, String type) {
        public FieldSchema {
            values = values == null ? List.of() : List.copyOf(values);
        }

        public boolean supported() {
            return !UNSUPPORTED.equals(kind);
        }
    }

    public record ComponentTypeSchema(String name, List<FieldSchema> fields) {
        public ComponentTypeSchema {
            fields = List.copyOf(fields);
        }

        Optional<FieldSchema> field(String fieldName) {
            return fields.stream().filter(f -> f.name().equals(fieldName)).findFirst();
        }
    }

    private final String setup;
    private final Map<String, ComponentTypeSchema> components;
    private final Map<String, Map<String, String>> prefabs;

    private ComponentSchemaDocument(String setup, Map<String, ComponentTypeSchema> components,
            Map<String, Map<String, String>> prefabs) {
        this.setup = setup;
        this.components = Collections.unmodifiableMap(components);
        this.prefabs = Collections.unmodifiableMap(prefabs);
    }

    /** Where the schema task writes a game's schema. */
    public static Path fileFor(ProjectInspector.GameProject game) {
        return game.root().resolve("core/build/ember/component-schema.json");
    }

    public static ComponentSchemaDocument read(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.toString());
    }

    /**
     * Parses schema JSON.
     *
     * @throws IOException naming {@code source} when the text is not a version-1 schema
     */
    public static ComponentSchemaDocument parse(String json, String source) throws IOException {
        JsonValue root;
        try {
            root = new JsonReader().parse(json);
        } catch (SerializationException e) {
            throw new IOException(source + " is not valid JSON: " + e.getMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new IOException(source + " must hold a JSON object");
        }
        int version = root.getInt("version", -1);
        if (version != VERSION) {
            throw new IOException(source + ": schema version " + version + " is not supported (expected " + VERSION
                    + "); rebuild it with Refresh schema");
        }
        JsonValue list = root.get("components");
        if (list == null || !list.isArray()) {
            throw new IOException(source + ": \"components\" must be an array");
        }
        Map<String, ComponentTypeSchema> components = new LinkedHashMap<>();
        for (JsonValue c = list.child; c != null; c = c.next) {
            String name = c.getString("name", null);
            JsonValue fields = c.get("fields");
            if (name == null || fields == null || !fields.isArray()) {
                throw new IOException(source + ": every component needs \"name\" and a \"fields\" array");
            }
            List<FieldSchema> out = new ArrayList<>();
            for (JsonValue f = fields.child; f != null; f = f.next) {
                String fieldName = f.getString("name", null);
                String kind = f.getString("kind", null);
                if (fieldName == null || kind == null) {
                    throw new IOException(source + ": a field of " + name + " has no \"name\" or \"kind\"");
                }
                JsonValue values = f.get("values");
                JsonValue defaultValue = f.get("default");
                out.add(new FieldSchema(fieldName, kind,
                        values == null ? List.of() : List.of(values.asStringArray()),
                        defaultValue == null ? "null" : TypedFieldEditor.json(defaultValue),
                        f.getString("type", null)));
            }
            components.put(name, new ComponentTypeSchema(name, out));
        }
        Map<String, Map<String, String>> prefabs = new LinkedHashMap<>();
        JsonValue prefabList = root.get("prefabs");
        if (prefabList != null && prefabList.isObject()) {
            for (JsonValue p = prefabList.child; p != null; p = p.next) {
                Map<String, String> payloads = new LinkedHashMap<>();
                for (JsonValue c = p.child; c != null; c = c.next) {
                    payloads.put(c.name, TypedFieldEditor.json(c));
                }
                prefabs.put(p.name, Collections.unmodifiableMap(payloads));
            }
        }
        return new ComponentSchemaDocument(root.getString("setup", ""), components, prefabs);
    }

    String setup() {
        return setup;
    }

    public Optional<ComponentTypeSchema> component(String name) {
        return Optional.ofNullable(components.get(name));
    }

    public List<String> componentNames() {
        return List.copyOf(components.keySet());
    }

    /** The prefab's component payloads (type to JSON text); empty for an unknown prefab. */
    public Map<String, String> prefabComponents(String prefabId) {
        return prefabId == null ? Map.of() : prefabs.getOrDefault(prefabId, Map.of());
    }

    /**
     * Whether the schema file is missing or older than the game's newest code or prefab file ({@code core/src} and
     * {@code core/assets/prefabs}). Kit sources are not checked: Refresh covers them.
     */
    public static boolean stale(Path schemaFile, ProjectInspector.GameProject game) throws IOException {
        if (!Files.isRegularFile(schemaFile, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        FileTime built = Files.getLastModifiedTime(schemaFile);
        for (Path dir : List.of(game.root().resolve("core/src"), game.root().resolve("core/assets/prefabs"))) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(dir)) {
                boolean newer = files.filter(Files::isRegularFile).anyMatch(p -> {
                    try {
                        return Files.getLastModifiedTime(p).compareTo(built) > 0;
                    } catch (IOException e) {
                        return true;
                    }
                });
                if (newer) {
                    return true;
                }
            }
        }
        return false;
    }
}
