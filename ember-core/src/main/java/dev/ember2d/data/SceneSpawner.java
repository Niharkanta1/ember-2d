package dev.ember2d.data;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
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
 *
 * <p>An optional top-level {@code settings} object (F-046) names the map, the camera's start, zoom and bounds, and the
 * music; it is validated with the entities and returned by {@link #settings}. {@code SceneSpawner} does not apply it:
 * {@code ember.scene.SceneLoader} does.
 */
@PublicApi
public final class SceneSpawner {

    /** The only scene data version so far; migrations come with version 2. */
    public static final int VERSION = 1;

    private static final Set<String> TOP_LEVEL = Set.of("version", "settings", "entities");
    private static final Set<String> SETTINGS_KEYS = Set.of("map", "camera", "music", "lighting");
    private static final Set<String> CAMERA_KEYS = Set.of("position", "zoom", "bounds");
    private static final Set<String> MUSIC_KEYS = Set.of("id", "fade", "loop");
    private static final Set<String> ENTITY_KEYS = Set.of("id", "name", "tags", "prefab", "position", "components");

    private record Parsed(SceneSettings settings, List<EntityData> entities) {
    }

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
        List<EntityData> entities = read(sceneId).entities();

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

    /**
     * Validates the whole scene file (settings and entities, F-046) and returns its settings; spawns nothing.
     * A file without {@code settings} returns settings with nothing set.
     *
     * @throws SceneDataException if the file has any problem
     * @throws IllegalArgumentException if the manifest does not list the scene
     */
    public SceneSettings settings(String sceneId) {
        return read(sceneId).settings();
    }

    private Parsed read(String sceneId) {
        if (!assets.contains(sceneId)) {
            throw new IllegalArgumentException("Unknown scene \"" + sceneId + "\": not in the asset manifest");
        }
        String file = assets.path(sceneId);
        JsonValue loaded = assets.get(sceneId, JsonValue.class);
        // Work on a copy so the loaded asset is never changed.
        JsonValue root = loaded == null ? null : new JsonReader().parse(loaded.toJson(JsonWriter.OutputType.json));
        List<String> problems = new ArrayList<>();
        Parsed parsed = parse(file, root, problems);
        if (!problems.isEmpty()) {
            throw new SceneDataException("Invalid scene \"" + sceneId + "\"", problems);
        }
        return parsed;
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

    private Parsed parse(String file, JsonValue root, List<String> problems) {
        List<EntityData> entities = new ArrayList<>();
        if (root == null || !root.isObject()) {
            problems.add(file + ": must be a JSON object with \"version\" and \"entities\"");
            return new Parsed(SceneSettings.NONE, entities);
        }
        for (JsonValue key = root.child; key != null; key = key.next) {
            if (!TOP_LEVEL.contains(key.name)) {
                problems.add(file + ": unknown field \"" + key.name + "\" (expected version, settings, entities)");
            }
        }
        JsonValue version = root.get("version");
        if (version == null || !version.isLong()) {
            problems.add(file + ": \"version\" is required (a whole number; current is " + VERSION + ")");
        } else if (version.asInt() != VERSION) {
            problems.add(file + ": unsupported version " + version.asLong() + " (this Ember2D reads version "
                    + VERSION + ")");
        }
        SceneSettings settings = settings(file, root.get("settings"), problems);
        JsonValue list = root.get("entities");
        if (list == null || !list.isArray()) {
            problems.add(file + ": \"entities\" is required (an array)");
            return new Parsed(settings, entities);
        }
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (JsonValue e = list.child; e != null; e = e.next, index++) {
            EntityData data = entity(file, index, e, ids, problems);
            if (data != null) {
                entities.add(data);
            }
        }
        return new Parsed(settings, entities);
    }

    private SceneSettings settings(String file, JsonValue s, List<String> problems) {
        if (s == null || s.isNull()) {
            return SceneSettings.NONE;
        }
        String where = file + ": settings";
        if (!s.isObject()) {
            problems.add(where + ": must be an object with map, camera, music, lighting");
            return SceneSettings.NONE;
        }
        unknownKeys(where, s, SETTINGS_KEYS, problems);

        String map = null;
        JsonValue mapValue = s.get("map");
        if (mapValue != null && !mapValue.isNull()) {
            map = manifestId(where + ".map", mapValue, "map", problems);
        }

        Vector2 position = null;
        Float zoom = null;
        boolean boundsFromMap = false;
        Rectangle bounds = null;
        JsonValue camera = s.get("camera");
        if (camera != null && !camera.isNull()) {
            String cam = where + ".camera";
            if (!camera.isObject()) {
                problems.add(cam + ": must be an object with position, zoom, bounds");
            } else {
                unknownKeys(cam, camera, CAMERA_KEYS, problems);
                JsonValue p = camera.get("position");
                if (p != null && !p.isNull()) {
                    float[] xy = position(p);
                    if (xy == null) {
                        problems.add(cam + ".position: must be [x, y] or {\"x\": x, \"y\": y} with numbers");
                    } else {
                        position = new Vector2(xy[0], xy[1]);
                    }
                }
                JsonValue z = camera.get("zoom");
                if (z != null && !z.isNull()) {
                    if (!z.isNumber() || !(z.asFloat() > 0f) || Float.isInfinite(z.asFloat())) {
                        problems.add(cam + ".zoom: must be a number > 0");
                    } else {
                        zoom = z.asFloat();
                    }
                }
                JsonValue b = camera.get("bounds");
                if (b != null && !b.isNull()) {
                    if (b.isString() && b.asString().equals("map")) {
                        boundsFromMap = true;
                        if (mapValue == null || mapValue.isNull()) {
                            problems.add(cam + ".bounds: \"map\" needs settings.map");
                        }
                    } else if (b.isArray() && b.size == 4 && allNumbers(b)) {
                        float[] r = b.asFloatArray();
                        if (!(r[2] > 0f) || !(r[3] > 0f)) {
                            problems.add(cam + ".bounds: width and height must be > 0");
                        } else {
                            bounds = new Rectangle(r[0], r[1], r[2], r[3]);
                        }
                    } else {
                        problems.add(cam + ".bounds: must be \"map\" or [x, y, width, height]");
                    }
                }
            }
        }

        String music = null;
        float fade = 0f;
        boolean loop = true;
        JsonValue m = s.get("music");
        if (m != null && !m.isNull()) {
            String mus = where + ".music";
            if (!m.isObject()) {
                problems.add(mus + ": must be an object with id, fade, loop");
            } else {
                unknownKeys(mus, m, MUSIC_KEYS, problems);
                JsonValue id = m.get("id");
                if (id == null || id.isNull()) {
                    problems.add(mus + ".id: is required (a music manifest ID)");
                } else {
                    music = manifestId(mus + ".id", id, "music", problems);
                }
                JsonValue f = m.get("fade");
                if (f != null && !f.isNull()) {
                    if (!f.isNumber() || !(f.asFloat() >= 0f) || Float.isInfinite(f.asFloat())) {
                        problems.add(mus + ".fade: must be a number of seconds >= 0");
                    } else {
                        fade = f.asFloat();
                    }
                }
                JsonValue l = m.get("loop");
                if (l != null && !l.isNull()) {
                    if (!l.isBoolean()) {
                        problems.add(mus + ".loop: must be true or false");
                    } else {
                        loop = l.asBoolean();
                    }
                }
            }
        }
        SceneLightingData lighting = null;
        JsonValue l = s.get("lighting");
        if (l != null && !l.isNull()) {
            lighting = SceneLightingData.parse(where + ".lighting", l, assets, problems);
        }
        return new SceneSettings(map, position, zoom, boundsFromMap, bounds, music, fade, loop, lighting);
    }

    private String manifestId(String where, JsonValue value, String kind, List<String> problems) {
        if (!value.isString() || value.asString().isBlank()) {
            problems.add(where + ": must be a " + kind + " manifest ID (a non-blank string)");
            return null;
        }
        String id = value.asString();
        if (!assets.contains(id)) {
            problems.add(where + ": unknown " + kind + " \"" + id + "\" (not in the asset manifest)");
            return null;
        }
        return id;
    }

    private static void unknownKeys(String where, JsonValue object, Set<String> allowed, List<String> problems) {
        for (JsonValue key = object.child; key != null; key = key.next) {
            if (!allowed.contains(key.name)) {
                problems.add(where + ": unknown field \"" + key.name + "\" (expected " + allowed + ")");
            }
        }
    }

    private static boolean allNumbers(JsonValue array) {
        for (JsonValue v = array.child; v != null; v = v.next) {
            if (!v.isNumber()) {
                return false;
            }
        }
        return true;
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
