package dev.ember2d.editor.lighting;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneDataException;
import dev.ember2d.data.SceneLightingData;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.event.EventBus;
import dev.ember2d.light.LightingKit;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The lit Scene View's world (F-060): the open scene document spawned by the runtime's own {@link SceneSpawner}, so
 * every value means what it means in the game. Only what lighting draws is kept: {@code Sprite}, {@code Text},
 * {@code Light} and {@code LightOccluder} (prefab fields first, the scene's over them, as F-050); a prefab's
 * {@code Transform} rotation and scale are applied after spawning. Game components are skipped. An entity whose
 * values the runtime refuses is left out with a problem; the others still show.
 */
public final class LightingWorld {

    /** The components the preview spawns. */
    public static final Set<String> KEPT = Set.of("Sprite", "Text", "Light", "LightOccluder");
    static final String SCENE_ID = "scene.editor-lighting-preview";
    /** Prefabs are inlined, so nothing is ever published; a do-nothing bus keeps the editor off internal classes. */
    private static final EventBus NO_EVENTS = (EventBus) Proxy.newProxyInstance(EventBus.class.getClassLoader(),
            new Class<?>[] {EventBus.class}, (proxy, method, args) -> switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "LightingWorld.NO_EVENTS";
                default -> method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == int.class ? 0 : null;
            });

    private final World world = new World(false);
    private final Map<String, Integer> entities = new LinkedHashMap<>();
    private final List<String> problems = new ArrayList<>();
    private SceneLightingData lighting;

    private LightingWorld() {
    }

    /**
     * Builds the world.
     *
     * @param prefabComponents a prefab ID's component payloads (component name to JSON), empty when unknown
     * @param listed           whether the game's manifest lists an asset ID (normal map pairs are checked)
     */
    public static LightingWorld build(EcsSceneDocument document, Function<String, Map<String, String>> prefabComponents,
            Predicate<String> listed) {
        LightingWorld out = new LightingWorld();
        List<JsonValue> kept = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        List<float[]> transforms = new ArrayList<>();
        for (EcsSceneDocument.EntityDocument entity : document.entities()) {
            Map<String, JsonValue> merged = merged(entity, prefabComponents);
            JsonValue components = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, JsonValue> e : merged.entrySet()) {
                if (KEPT.contains(e.getKey())) {
                    components.addChild(e.getKey(), copy(e.getValue()));
                }
            }
            if (components.child == null) {
                continue;
            }
            JsonValue data = new JsonValue(JsonValue.ValueType.object);
            data.addChild("id", new JsonValue(entity.id()));
            if (entity.name() != null) {
                data.addChild("name", new JsonValue(entity.name()));
            }
            JsonValue position = new JsonValue(JsonValue.ValueType.array);
            position.addChild(new JsonValue((double) entity.x()));
            position.addChild(new JsonValue((double) entity.y()));
            data.addChild("position", position);
            data.addChild("components", components);
            kept.add(data);
            ids.add(entity.id());
            transforms.add(transform(merged.get("Transform")));
        }

        JsonValue settings = null;
        if (document.settings().lighting() != null) {
            settings = new JsonValue(JsonValue.ValueType.object);
            settings.addChild("lighting", new JsonReader().parse(lightingJson(document)));
        }
        out.lighting = out.readLighting(settings, listed);
        IntArray spawned = out.spawn(kept, null, listed);
        if (spawned != null) {
            for (int i = 0; i < ids.size(); i++) {
                out.entities.put(ids.get(i), spawned.get(i));
            }
        } else {   // one at a time, so a bad entity does not hide the others
            for (int i = 0; i < kept.size(); i++) {
                IntArray one = out.spawn(List.of(kept.get(i)), entityName(kept.get(i)), listed);
                if (one != null && one.size == 1) {
                    out.entities.put(ids.get(i), one.first());
                }
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            Integer e = out.entities.get(ids.get(i));
            float[] t = transforms.get(i);
            if (e != null && t != null) {
                Transform transform = out.world.get(e, Transform.class);
                transform.rotation = t[0];
                transform.previousRotation = t[0];
                transform.scale.set(t[1], t[2]);
            }
        }
        return out;
    }

    public World world() {
        return world;
    }

    /** Scene entity ID to world entity, in scene order. */
    public Map<String, Integer> entities() {
        return Collections.unmodifiableMap(entities);
    }

    /** The scene's lighting block as the runtime reads it, or null (none, or not valid). */
    public SceneLightingData lighting() {
        return lighting;
    }

    public List<String> problems() {
        return List.copyOf(problems);
    }

    private SceneLightingData readLighting(JsonValue settings, Predicate<String> listed) {
        if (settings == null) {
            return null;
        }
        JsonValue root = scene(List.of(), settings);
        try {
            return spawner(root, listed).settings(SCENE_ID).lighting();
        } catch (SceneDataException e) {
            for (String p : e.problems()) {
                problems.add("Lighting block: " + p.replace(SCENE_ID + ": ", ""));
            }
            return null;
        }
    }

    private IntArray spawn(List<JsonValue> entityData, String reportAs, Predicate<String> listed) {
        JsonValue root = scene(entityData, null);
        try {
            return spawner(root, listed).spawn(world, SCENE_ID);
        } catch (SceneDataException e) {
            if (reportAs != null) {
                for (String p : e.problems()) {
                    problems.add("Lighting preview: " + reportAs + " is left out: " + p.replace(SCENE_ID + ": ", ""));
                }
            }
            return null;
        } catch (RuntimeException e) {
            if (reportAs != null) {
                problems.add("Lighting preview: " + reportAs + " is left out: " + e.getMessage());
            }
            return null;
        }
    }

    private static JsonValue scene(List<JsonValue> entityData, JsonValue settings) {
        JsonValue root = new JsonValue(JsonValue.ValueType.object);
        root.addChild("version", new JsonValue(1L));
        if (settings != null) {
            root.addChild("settings", copy(settings));
        }
        JsonValue list = new JsonValue(JsonValue.ValueType.array);
        for (JsonValue e : entityData) {
            list.addChild(copy(e));
        }
        root.addChild("entities", list);
        return root;
    }

    private static SceneSpawner spawner(JsonValue root, Predicate<String> listed) {
        ComponentRegistry registry = new ComponentRegistry();
        LightingKit.register(registry);
        Assets assets = sceneAssets(root, listed);
        return new SceneSpawner(new PrefabLibrary(registry, assets, NO_EVENTS), assets);
    }

    /** Assets that hold only the preview scene; other IDs are "listed" when the game's manifest lists them. */
    private static Assets sceneAssets(JsonValue root, Predicate<String> listed) {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> SCENE_ID.equals(args[0]) ? root : null;
                    case "contains", "isLoaded" -> SCENE_ID.equals(args[0]) || listed.test((String) args[0]);
                    case "path" -> SCENE_ID.equals(args[0]) ? "the open scene" : (String) args[0];
                    case "generation" -> 0;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "LightingWorld.assets";
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : null;
                });
    }

    private static String lightingJson(EcsSceneDocument document) {
        return document.settings().lighting().toJsonText();   // the block as the editor writes it
    }

    private static String entityName(JsonValue data) {
        String name = data.getString("name", null);
        return "\"" + (name == null || name.isBlank() ? data.getString("id") : name) + "\"";
    }

    /** Prefab payloads, then the scene's fields over them (as the Scene View, F-050). */
    static Map<String, JsonValue> merged(EcsSceneDocument.EntityDocument entity,
            Function<String, Map<String, String>> prefabComponents) {
        Map<String, JsonValue> result = new LinkedHashMap<>();
        if (entity.prefab() != null && prefabComponents != null) {
            for (Map.Entry<String, String> e : prefabComponents.apply(entity.prefab()).entrySet()) {
                JsonValue payload = parse(e.getValue());
                if (payload != null) {
                    result.put(e.getKey(), payload);
                }
            }
        }
        for (Map.Entry<String, String> e : entity.components().entrySet()) {
            JsonValue payload = parse(e.getValue());
            if (payload == null) {
                continue;
            }
            JsonValue base = result.get(e.getKey());
            if (base == null) {
                result.put(e.getKey(), payload);
                continue;
            }
            for (JsonValue field = payload.child; field != null; field = field.next) {
                base.remove(field.name);
                base.addChild(field.name, copy(field));
            }
        }
        return result;
    }

    /** Rotation, scale x and y of a prefab's Transform payload, or null when it sets neither. */
    private static float[] transform(JsonValue t) {
        if (t == null) {
            return null;
        }
        float rotation = t.getFloat("rotation", 0f);
        float sx = 1f;
        float sy = 1f;
        JsonValue s = t.get("scale");
        if (s != null && s.isArray() && s.size == 2) {
            sx = s.child.asFloat();
            sy = s.child.next.asFloat();
        } else if (s != null && s.isObject()) {
            sx = s.getFloat("x", 1f);
            sy = s.getFloat("y", 1f);
        }
        return rotation == 0f && sx == 1f && sy == 1f ? null : new float[] {rotation, sx, sy};
    }

    private static JsonValue parse(String json) {
        try {
            JsonValue v = new JsonReader().parse(json);
            return v != null && v.isObject() ? v : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A detached deep copy (addChild relinks nodes). */
    static JsonValue copy(JsonValue v) {
        JsonValue c = new JsonReader().parse("{\"v\": " + v.toJson(JsonWriter.OutputType.json) + "}").get("v");
        c.setName(v.name);
        c.parent = null;
        c.prev = null;
        c.next = null;
        return c;
    }
}
