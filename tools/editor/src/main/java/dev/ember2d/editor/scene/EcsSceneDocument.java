package dev.ember2d.editor.scene;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record EcsSceneDocument(List<EntityDocument> entities, SceneSettingsDocument settings) {

    private static final String TRANSFORM = "Transform";

    public EcsSceneDocument {
        entities = List.copyOf(Objects.requireNonNull(entities, "entities"));
        settings = settings == null ? SceneSettingsDocument.NONE : settings;
        Set<String> ids = new HashSet<>();
        for (EntityDocument entity : entities) {
            if (!ids.add(entity.id())) {
                throw new IllegalArgumentException("Duplicate entity ID: " + entity.id());
            }
        }
    }

    public EcsSceneDocument(List<EntityDocument> entities) {
        this(entities, SceneSettingsDocument.NONE);
    }

    public static EcsSceneDocument empty() {
        return new EcsSceneDocument(List.of());
    }

    /** The same document with new scene settings (F-046). */
    public EcsSceneDocument withSettings(SceneSettingsDocument updated) {
        return new EcsSceneDocument(entities, updated);
    }

    private EcsSceneDocument withEntities(List<EntityDocument> updated) {
        return new EcsSceneDocument(updated, settings);
    }

    public EntityDocument entity(String id) {
        return entities.stream().filter(entity -> entity.id().equals(id)).findFirst().orElse(null);
    }

    public EcsSceneDocument addEntity() {
        List<EntityDocument> updated = new ArrayList<>(entities);
        updated.add(new EntityDocument(UUID.randomUUID().toString(), "Entity", List.of(), null, 0f, 0f, Map.of()));
        return withEntities(updated);
    }

    public EcsSceneDocument removeEntity(String id) {
        Objects.requireNonNull(id, "id");
        if (entity(id) == null) {
            throw new IllegalArgumentException("Entity does not exist: " + id);
        }
        return withEntities(entities.stream().filter(entity -> !entity.id().equals(id)).toList());
    }

    public EcsSceneDocument updateEntity(String id, String name, List<String> tags) {
        return replaceEntity(id, entity -> new EntityDocument(entity.id(), name, tags, entity.prefab(),
                entity.x(), entity.y(), entity.components()));
    }

    /** Sets the prefab ID (blank for none) and the position (F-045). */
    public EcsSceneDocument updatePlacement(String id, String prefab, float x, float y) {
        return replaceEntity(id, entity -> new EntityDocument(entity.id(), entity.name(), entity.tags(), prefab,
                x, y, entity.components()));
    }

    public EcsSceneDocument addComponent(String entityId, String componentType) {
        String type = requireText(componentType, "component type");
        return replaceEntity(entityId, entity -> {
            if (TRANSFORM.equals(type)) {
                throw new IllegalArgumentException("Transform is set with Position, not as a component.");
            }
            if (entity.components().containsKey(type)) {
                throw new IllegalArgumentException("Entity already has component " + type + ".");
            }
            Map<String, String> components = new LinkedHashMap<>(entity.components());
            components.put(type, "{}");
            return new EntityDocument(entity.id(), entity.name(), entity.tags(), entity.prefab(), entity.x(),
                    entity.y(), components);
        });
    }

    public EcsSceneDocument updateComponent(String entityId, String componentType, String componentJson) {
        String type = requireText(componentType, "component type");
        String normalizedJson = normalizeComponentJson(componentJson);
        return replaceEntity(entityId, entity -> {
            if (!entity.components().containsKey(type)) {
                throw new IllegalArgumentException("Entity does not have component " + type + ".");
            }
            Map<String, String> components = new LinkedHashMap<>(entity.components());
            components.put(type, normalizedJson);
            return new EntityDocument(entity.id(), entity.name(), entity.tags(), entity.prefab(), entity.x(),
                    entity.y(), components);
        });
    }

    public EcsSceneDocument removeComponent(String entityId, String componentType) {
        String type = requireText(componentType, "component type");
        return replaceEntity(entityId, entity -> {
            if (!entity.components().containsKey(type)) {
                throw new IllegalArgumentException("Entity does not have component " + type + ".");
            }
            Map<String, String> components = new LinkedHashMap<>(entity.components());
            components.remove(type);
            return new EntityDocument(entity.id(), entity.name(), entity.tags(), entity.prefab(), entity.x(),
                    entity.y(), components);
        });
    }

    static String normalizeComponentJson(String json) {
        if (json == null) {
            throw new IllegalArgumentException("Component JSON must not be null.");
        }
        try {
            JsonValue value = new JsonReader().parse(json);
            if (value == null || !value.isObject()) {
                throw new IllegalArgumentException("Component data must be a JSON object.");
            }
            return value.prettyPrint(JsonWriter.OutputType.json, 100);
        } catch (SerializationException e) {
            throw new IllegalArgumentException("Invalid component JSON: " + e.getMessage(), e);
        }
    }

    private EcsSceneDocument replaceEntity(String id, EntityUpdater updater) {
        Objects.requireNonNull(id, "id");
        boolean found = false;
        List<EntityDocument> updated = new ArrayList<>(entities.size());
        for (EntityDocument entity : entities) {
            if (entity.id().equals(id)) {
                updated.add(updater.update(entity));
                found = true;
            } else {
                updated.add(entity);
            }
        }
        if (!found) {
            throw new IllegalArgumentException("Entity does not exist: " + id);
        }
        return withEntities(updated);
    }

    private static String requireText(String value, String description) {
        String normalized = Objects.requireNonNull(value, description).trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(description + " must not be blank.");
        }
        return normalized;
    }

    private static List<String> copyTags(List<String> tags) {
        List<String> copied = new ArrayList<>();
        for (String tag : Objects.requireNonNull(tags, "tags")) {
            copied.add(requireText(tag, "tag"));
        }
        return List.copyOf(copied);
    }

    private static String optionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static float requireFinite(float value, String description) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(description + " must be a finite number.");
        }
        return value;
    }

    private static Map<String, String> copyComponents(Map<String, String> components) {
        Map<String, String> copied = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : Objects.requireNonNull(components, "components").entrySet()) {
            String type = requireText(entry.getKey(), "component type");
            if (TRANSFORM.equals(type)) {
                throw new IllegalArgumentException("Transform is set with position, not as a component.");
            }
            if (copied.putIfAbsent(type, normalizeComponentJson(entry.getValue())) != null) {
                throw new IllegalArgumentException("Duplicate component type: " + type);
            }
        }
        return Collections.unmodifiableMap(copied);
    }

    /**
     * One entity of the runtime scene format (F-045): {@code prefab} is a manifest prefab ID or null, and
     * {@code x}/{@code y} the spawn position. Component payloads are JSON objects kept as text.
     */
    public record EntityDocument(String id, String name, List<String> tags, String prefab, float x, float y,
                          Map<String, String> components) {
        public EntityDocument {
            id = requireText(id, "entity ID");
            name = requireText(name, "entity name");
            tags = copyTags(tags);
            prefab = optionalText(prefab);
            x = requireFinite(x, "position x");
            y = requireFinite(y, "position y");
            components = copyComponents(components);
        }
    }

    @FunctionalInterface
    private interface EntityUpdater {
        EntityDocument update(EntityDocument entity);
    }
}
