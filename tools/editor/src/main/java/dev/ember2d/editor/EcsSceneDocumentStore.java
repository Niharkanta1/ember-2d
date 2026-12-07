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

final class EcsSceneDocumentStore {

    private static final int SCHEMA_VERSION = 1;
    private static final Set<String> ROOT_FIELDS = Set.of("schemaVersion", "entities");
    private static final Set<String> ENTITY_FIELDS = Set.of("id", "name", "tags", "components");

    static Path fileFor(ProjectInspector.GameProject game) {
        return Objects.requireNonNull(game, "game").root().resolve("editor/scenes/main.scene.json");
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
        if (!root.isObject()) {
            throw new IOException("ECS scene file must contain a JSON object: " + normalizedFile);
        }
        validateFields(root, ROOT_FIELDS, "scene", normalizedFile);

        JsonValue version = root.get("schemaVersion");
        if (version == null || !version.isNumber() || version.asDouble() != SCHEMA_VERSION) {
            throw new IOException("Unsupported ECS scene schema version in " + normalizedFile);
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
        JsonValue tagsValue = value.get("tags");
        JsonValue componentsValue = value.get("components");
        if (id == null || !id.isString() || name == null || !name.isString()) {
            throw new IOException("ECS scene entity requires string id and name fields: " + file);
        }
        if (tagsValue == null || !tagsValue.isArray() || componentsValue == null || !componentsValue.isObject()) {
            throw new IOException("ECS scene entity requires tags array and components object fields: " + file);
        }

        List<String> tags = new ArrayList<>();
        for (JsonValue tag : tagsValue) {
            if (!tag.isString()) {
                throw new IOException("ECS scene entity tags must be strings: " + file);
            }
            tags.add(tag.asString());
        }

        Map<String, String> components = new LinkedHashMap<>();
        Iterator<JsonValue> iterator = componentsValue.iterator();
        while (iterator.hasNext()) {
            JsonValue component = iterator.next();
            if (!component.isObject()) {
                throw new IOException("ECS scene component data must be an object for '" + component.name()
                        + "' in " + file);
            }
            components.put(component.name(), component.prettyPrint(JsonWriter.OutputType.json, 100));
        }
        try {
            return new EcsSceneDocument.EntityDocument(id.asString(), name.asString(), tags, components);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid ECS scene entity in " + file + ": " + e.getMessage(), e);
        }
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
        root.addChild("schemaVersion", new JsonValue(SCHEMA_VERSION));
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
}
