package dev.ember2d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reads and writes a game's editor scene in the runtime scene format (F-045), which {@code SceneSpawner} loads:
 * {@code {"version": 1, "entities": [{id, name, tags, prefab, position, components}]}}.
 */
final class EcsSceneDocumentStore {

    private static final int VERSION = 1;
    private static final Set<String> ROOT_FIELDS = Set.of("version", "entities");
    private static final Set<String> ENTITY_FIELDS = Set.of("id", "name", "tags", "prefab", "position", "components");

    /** The game's scene file, inside its assets so the manifest can list it as {@code scene.main}. */
    static Path fileFor(ProjectInspector.GameProject game) {
        return Objects.requireNonNull(game, "game").root().resolve("core/assets/scenes/main.scene.json");
    }

    EcsSceneDocument load(Path file) throws IOException {
        Path normalizedFile = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalizedFile)) {
            throw new IOException("ECS scene file must not be a symbolic link: " + normalizedFile);
        }
        if (!Files.exists(normalizedFile)) {
            return EcsSceneDocument.empty();
        }

        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(normalizedFile, StandardCharsets.UTF_8));
        } catch (SerializationException e) {
            throw new IOException("Invalid ECS scene JSON in " + normalizedFile, e);
        }
        if (root == null || !root.isObject()) {
            throw new IOException("ECS scene file must contain a JSON object: " + normalizedFile);
        }
        if (root.has("schemaVersion")) {
            throw new IOException("This scene uses the old editor-only format (\"schemaVersion\"), which games "
                    + "cannot load. Re-create it in the runtime format (\"version\": 1, F-045): " + normalizedFile);
        }
        validateFields(root, ROOT_FIELDS, "scene", normalizedFile);

        JsonValue version = root.get("version");
        if (version == null || !version.isLong() || version.asLong() != VERSION) {
            throw new IOException("Unsupported scene version in " + normalizedFile + " (expected \"version\": "
                    + VERSION + ")");
        }
        JsonValue entitiesValue = root.get("entities");
        if (entitiesValue == null || !entitiesValue.isArray()) {
            throw new IOException("ECS scene entities must be a JSON array: " + normalizedFile);
        }

        List<EcsSceneDocument.EntityDocument> entities = new ArrayList<>();
        for (JsonValue entityValue : entitiesValue) {
            entities.add(readEntity(entityValue, normalizedFile));
        }
        try {
            return new EcsSceneDocument(entities);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid ECS scene data in " + normalizedFile + ": " + e.getMessage(), e);
        }
    }

    void save(Path file, EcsSceneDocument document) throws IOException {
        Path normalizedFile = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        Objects.requireNonNull(document, "document");
        if (Files.isSymbolicLink(normalizedFile)) {
            throw new IOException("ECS scene file must not be a symbolic link: " + normalizedFile);
        }
        String serialized = encode(document);
        Path parent = normalizedFile.getParent();
        Files.createDirectories(parent);
        String prefix = normalizedFile.getFileName().toString();
        if (prefix.length() < 3) {
            prefix = "scene";
        }
        Path temporaryFile = Files.createTempFile(parent, prefix, ".tmp");
        boolean moved = false;
        try {
            Files.writeString(temporaryFile, serialized, StandardCharsets.UTF_8);
            try {
                Files.move(temporaryFile, normalizedFile, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                moved = true;
            } catch (AtomicMoveNotSupportedException e) {
                throw new IOException("Cannot atomically replace ECS scene file " + normalizedFile, e);
            }
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    void delete(Path file) throws IOException {
        Path normalizedFile = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (!Files.isRegularFile(normalizedFile, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("ECS scene file is missing or is not a regular file: " + normalizedFile);
        }
        Files.delete(normalizedFile);
    }

    private EcsSceneDocument.EntityDocument readEntity(JsonValue value, Path file) throws IOException {
        if (!value.isObject()) {
            throw new IOException("ECS scene entity must be an object: " + file);
        }
        validateFields(value, ENTITY_FIELDS, "entity", file);

        JsonValue id = value.get("id");
        JsonValue name = value.get("name");
        if (id == null || !id.isString() || name == null || !name.isString()) {
            throw new IOException("ECS scene entity requires string id and name fields: " + file);
        }

        List<String> tags = new ArrayList<>();
        JsonValue tagsValue = value.get("tags");
        if (tagsValue != null && !tagsValue.isNull()) {
            if (!tagsValue.isArray()) {
                throw new IOException("ECS scene entity tags must be an array of strings: " + file);
            }
            for (JsonValue tag : tagsValue) {
                if (!tag.isString()) {
                    throw new IOException("ECS scene entity tags must be strings: " + file);
                }
                tags.add(tag.asString());
            }
        }

        String prefab = null;
        JsonValue prefabValue = value.get("prefab");
        if (prefabValue != null && !prefabValue.isNull()) {
            if (!prefabValue.isString()) {
                throw new IOException("ECS scene entity prefab must be a prefab ID string: " + file);
            }
            prefab = prefabValue.asString();
        }

        float[] position = {0f, 0f};
        JsonValue positionValue = value.get("position");
        if (positionValue != null && !positionValue.isNull()) {
            position = readPosition(positionValue);
            if (position == null) {
                throw new IOException("ECS scene entity position must be [x, y] or {\"x\": x, \"y\": y}: " + file);
            }
        }

        Map<String, String> components = new LinkedHashMap<>();
        JsonValue componentsValue = value.get("components");
        if (componentsValue != null && !componentsValue.isNull()) {
            if (!componentsValue.isObject()) {
                throw new IOException("ECS scene entity components must be an object: " + file);
            }
            Iterator<JsonValue> iterator = componentsValue.iterator();
            while (iterator.hasNext()) {
                JsonValue component = iterator.next();
                if (!component.isObject()) {
                    throw new IOException("ECS scene component data must be an object for '" + component.name()
                            + "' in " + file);
                }
                components.put(component.name(), component.prettyPrint(JsonWriter.OutputType.json, 100));
            }
        }
        try {
            return new EcsSceneDocument.EntityDocument(id.asString(), name.asString(), tags, prefab,
                    position[0], position[1], components);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid ECS scene entity in " + file + ": " + e.getMessage(), e);
        }
    }

    private static float[] readPosition(JsonValue p) {
        if (p.isArray() && p.size == 2 && p.child.isNumber() && p.child.next.isNumber()) {
            return new float[] {p.child.asFloat(), p.child.next.asFloat()};
        }
        if (p.isObject() && p.size == 2 && p.has("x") && p.has("y") && p.get("x").isNumber()
                && p.get("y").isNumber()) {
            return new float[] {p.getFloat("x"), p.getFloat("y")};
        }
        return null;
    }

    private void validateFields(JsonValue object, Set<String> allowedFields, String description, Path file)
            throws IOException {
        for (JsonValue field : object) {
            if (!allowedFields.contains(field.name())) {
                throw new IOException("Unsupported " + description + " field '" + field.name() + "' in " + file);
            }
        }
    }

    private String encode(EcsSceneDocument document) throws IOException {
        JsonValue root = new JsonValue(JsonValue.ValueType.object);
        root.addChild("version", new JsonValue(VERSION));
        JsonValue entities = new JsonValue(JsonValue.ValueType.array);
        for (EcsSceneDocument.EntityDocument entity : document.entities()) {
            JsonValue entityValue = new JsonValue(JsonValue.ValueType.object);
            entityValue.addChild("id", new JsonValue(entity.id()));
            entityValue.addChild("name", new JsonValue(entity.name()));
            JsonValue tags = new JsonValue(JsonValue.ValueType.array);
            for (String tag : entity.tags()) {
                tags.addChild(new JsonValue(tag));
            }
            entityValue.addChild("tags", tags);
            if (entity.prefab() != null) {
                entityValue.addChild("prefab", new JsonValue(entity.prefab()));
            }
            JsonValue position = new JsonValue(JsonValue.ValueType.array);
            position.addChild(number(entity.x()));
            position.addChild(number(entity.y()));
            entityValue.addChild("position", position);

            JsonValue components = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, String> entry : entity.components().entrySet()) {
                JsonValue payload;
                try {
                    payload = new JsonReader().parse(entry.getValue());
                } catch (SerializationException e) {
                    throw new IOException("Invalid JSON for component " + entry.getKey(), e);
                }
                if (payload == null || !payload.isObject()) {
                    throw new IOException("Component data must be a JSON object: " + entry.getKey());
                }
                payload.setName(entry.getKey());
                components.addChild(payload);
            }
            entityValue.addChild("components", components);
            entities.addChild(entityValue);
        }
        root.addChild("entities", entities);
        return root.prettyPrint(JsonWriter.OutputType.json, 100) + System.lineSeparator();
    }

    /** Whole numbers are written without a fraction ({@code 2}, not {@code 2.0}). */
    private static JsonValue number(float value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9f) {
            return new JsonValue((long) value);
        }
        return new JsonValue((double) value, Float.toString(value));
    }
}
