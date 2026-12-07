package dev.ember2d.data;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Spawns the entities of a scene data file (F-045), a manifest entry of type {@code scene}, usually saved by the
 * standalone editor:
 *
 * <pre>{@code
 * { "version": 1, "entities": [
 *   { "id": "a1", "name": "Player", "tags": ["player"], "prefab": "hero", "position": [2, 3],
 *     "components": { "Health": { "max": 5 } } },
 *   { "id": "b2", "name": "Sign", "position": { "x": 6, "y": 1 },
 *     "components": { "Sprite": { "regionId": "tex.sign" } } } ] }
 * }</pre>
 *
 * The whole file is validated first; any problem fails the call with one {@link SceneDataException} and nothing is
 * spawned. Then every entity is created in file order:
 * <ul>
 *   <li>with {@code prefab}: as {@link PrefabLibrary#spawn} at {@code position}; each listed component overrides those
 *   fields of the prefab's component, or is added when the prefab has none;</li>
 *   <li>without: a new entity with a {@code Transform} at {@code position} and the listed components.</li>
 * </ul>
 * {@code name} and {@code tags} are set on the world. {@link EntitySpawned} is published for prefab-based entities
 * after all entities exist, as {@link MapSpawner} does.
 */
@PublicApi
public final class SceneSpawner {

    /** The only scene data version so far; migrations come with version 2. */
    public static final int VERSION = 1;

    private static final Set<String> TOP_LEVEL = Set.of("version", "entities");
    private static final Set<String> ENTITY_KEYS = Set.of("id", "name", "tags", "prefab", "position", "components");

    private record EntityData(String name, List<String> tags, String prefab, float x, float y,
                              List<PrefabLibrary.ComponentData> components) {
    }

    private final PrefabLibrary prefabs;
    private final Assets assets;

    public SceneSpawner(PrefabLibrary prefabs, Assets assets) {
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /**
     * Validates the scene, then spawns every entity in file order.
     *
     * @return the spawned entities, in file order
     * @throws SceneDataException if the file has any problem (nothing is spawned)
     * @throws IllegalArgumentException if the manifest does not list the scene
     */
    public IntArray spawn(World world, String sceneId) {
        Objects.requireNonNull(world, "world");
        if (!assets.contains(sceneId)) {
            throw new IllegalArgumentException("Unknown scene \"" + sceneId + "\": not in the asset manifest");
        }
        String file = assets.path(sceneId);
        JsonValue loaded = assets.get(sceneId, JsonValue.class);
        // Work on a copy so the loaded asset is never changed.
        JsonValue root = loaded == null ? null : new JsonReader().parse(loaded.toJson(JsonWriter.OutputType.json));
        List<String> problems = new ArrayList<>();
        List<EntityData> entities = parse(file, root, problems);
        if (!problems.isEmpty()) {
            throw new SceneDataException("Invalid scene \"" + sceneId + "\"", problems);
        }

        IntArray spawned = new IntArray(entities.size());
        List<PrefabLibrary.Instance> fromPrefabs = new ArrayList<>();
        for (EntityData data : entities) {
            int entity = data.prefab() != null ? spawnFromPrefab(world, data, fromPrefabs) : spawnInline(world, data);
            if (data.name() != null) {
                world.setName(entity, data.name());
            }
            for (String tag : data.tags()) {
                world.tag(entity, tag);
            }
            spawned.add(entity);
        }
        for (PrefabLibrary.Instance instance : fromPrefabs) {
            prefabs.finish(world, instance);
        }
        return spawned;
    }

    private int spawnFromPrefab(World world, EntityData data, List<PrefabLibrary.Instance> fromPrefabs) {
        PrefabLibrary.Instance instance = prefabs.create(world, data.prefab(), data.x(), data.y());
        for (PrefabLibrary.ComponentData component : data.components()) {
            Object existing = instance.components.get(component.type().name);
            if (existing != null) {
                PrefabLibrary.applyTo(component, existing);
            } else {
                Object added = PrefabLibrary.create(component);
                world.add(instance.entity, added);
                instance.components.put(component.type().name, added);
                instance.types.put(component.type().name, component.type());
            }
        }
        fromPrefabs.add(instance);
        return instance.entity;
    }

    private static int spawnInline(World world, EntityData data) {
        int entity = world.create();
        Transform transform = new Transform();
        transform.teleport(data.x(), data.y());
        world.add(entity, transform);
        for (PrefabLibrary.ComponentData component : data.components()) {
            world.add(entity, PrefabLibrary.create(component));
        }
        return entity;
    }

    // ---- validation ----

    private List<EntityData> parse(String file, JsonValue root, List<String> problems) {
        List<EntityData> entities = new ArrayList<>();
        if (root == null || !root.isObject()) {
            problems.add(file + ": must be a JSON object with \"version\" and \"entities\"");
            return entities;
        }
        for (JsonValue key = root.child; key != null; key = key.next) {
            if (!TOP_LEVEL.contains(key.name)) {
                problems.add(file + ": unknown field \"" + key.name + "\" (expected version, entities)");
            }
        }
        JsonValue version = root.get("version");
        if (version == null || !version.isLong()) {
            problems.add(file + ": \"version\" is required (a whole number; current is " + VERSION + ")");
        } else if (version.asInt() != VERSION) {
            problems.add(file + ": unsupported version " + version.asLong() + " (this Ember2D reads version "
                    + VERSION + ")");
        }
        JsonValue list = root.get("entities");
        if (list == null || !list.isArray()) {
            problems.add(file + ": \"entities\" is required (an array)");
            return entities;
        }
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (JsonValue e = list.child; e != null; e = e.next, index++) {
            EntityData data = entity(file, index, e, ids, problems);
            if (data != null) {
                entities.add(data);
            }
        }
        return entities;
    }

    private EntityData entity(String file, int index, JsonValue e, Set<String> ids, List<String> problems) {
        String label = file + ": entity #" + index;
        if (!e.isObject()) {
            problems.add(label + ": must be an object");
            return null;
        }
        String id = e.getString("id", null);
        String name = e.has("name") && e.get("name").isString() ? e.getString("name") : null;
        String where = label + describe(name, id);
        int before = problems.size();

        for (JsonValue key = e.child; key != null; key = key.next) {
            if (!ENTITY_KEYS.contains(key.name)) {
                problems.add(where + ": unknown field \"" + key.name + "\" (expected " + ENTITY_KEYS + ")");
            }
        }
        if (id == null || id.isBlank() || !e.get("id").isString()) {
            problems.add(where + ": \"id\" is required (a non-blank string)");
        } else if (!ids.add(id)) {
            problems.add(where + ": duplicate id \"" + id + "\"");
        }
        if (e.has("name") && !e.get("name").isString() && !e.get("name").isNull()) {
            problems.add(where + ": \"name\" must be a string");
        }

        List<String> tags = new ArrayList<>();
        JsonValue tagList = e.get("tags");
        if (tagList != null && !tagList.isNull()) {
            if (!tagList.isArray()) {
                problems.add(where + ": \"tags\" must be an array of strings");
            } else {
                for (JsonValue t = tagList.child; t != null; t = t.next) {
                    if (!t.isString() || t.asString().isBlank()) {
                        problems.add(where + ": \"tags\" must contain only non-blank strings");
                    } else {
                        tags.add(t.asString());
                    }
                }
            }
        }

        String prefab = null;
        JsonValue prefabValue = e.get("prefab");
        if (prefabValue != null && !prefabValue.isNull()) {
            if (!prefabValue.isString() || prefabValue.asString().isBlank()) {
                problems.add(where + ": \"prefab\" must be a prefab ID (a non-blank string)");
            } else {
                prefab = prefabValue.asString();
                checkPrefab(where, prefab, problems);
            }
        }

        float x = 0f;
        float y = 0f;
        JsonValue position = e.get("position");
        if (position != null && !position.isNull()) {
            float[] xy = position(position);
            if (xy == null) {
                problems.add(where + ": \"position\" must be [x, y] or {\"x\": x, \"y\": y} with numbers");
            } else {
                x = xy[0];
                y = xy[1];
            }
        }

        List<PrefabLibrary.ComponentData> components = new ArrayList<>();
        JsonValue comps = e.get("components");
        if (comps != null && !comps.isNull()) {
            if (!comps.isObject()) {
                problems.add(where + ": \"components\" must be an object of component name to field values");
            } else {
                for (JsonValue c = comps.child; c != null; c = c.next) {
                    if ("Transform".equals(c.name)) {
                        problems.add(where + ": Transform cannot be listed in \"components\"; use \"position\"");
                        continue;
                    }
                    PrefabLibrary.ComponentData data = prefabs.component(where, c, problems);
                    if (data != null) {
                        components.add(data);
                    }
                }
            }
        }
        return problems.size() == before ? new EntityData(name, List.copyOf(tags), prefab, x, y, components) : null;
    }

    private void checkPrefab(String where, String prefab, List<String> problems) {
        if (!prefabs.contains(prefab)) {
            problems.add(where + ": unknown prefab \"" + prefab + "\" (not in the asset manifest)");
            return;
        }
        try {
            prefabs.prefab(prefab);
        } catch (PrefabException e) {
            for (String problem : e.problems()) {
                problems.add(where + ": prefab \"" + prefab + "\": " + problem);
            }
        }
    }

    private static float[] position(JsonValue p) {
        if (p.isArray() && p.size == 2 && p.child.isNumber() && p.child.next.isNumber()) {
            return new float[] {p.child.asFloat(), p.child.next.asFloat()};
        }
        if (p.isObject() && p.size == 2 && p.has("x") && p.has("y") && p.get("x").isNumber()
                && p.get("y").isNumber()) {
            return new float[] {p.getFloat("x"), p.getFloat("y")};
        }
        return null;
    }

    private static String describe(String name, String id) {
        if (name != null && !name.isBlank()) {
            return " (\"" + name + "\")";
        }
        return id != null && !id.isBlank() ? " (id " + id + ")" : "";
    }
}
