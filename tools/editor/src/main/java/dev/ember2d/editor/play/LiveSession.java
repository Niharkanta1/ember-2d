package dev.ember2d.editor.play;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * What the editor knows about the linked game (F-051), without UI: its pause state and time scale, its entities, and
 * the component values of the live entity shown in the Inspector. Also the "Apply to scene" rules: a live entity
 * matches the scene entity with the same name, and applying a component writes only the values that differ from what
 * the scene already gives that entity, as one edit.
 */
public final class LiveSession {

    /** No live entity; the runtime's {@code World.NONE}. */
    public static final int NONE = -1;
    public static final String TRANSFORM = "Transform";

    /** One running entity. {@code name} may be null. */
    public record LiveEntity(int entity, String name, List<String> tags, List<String> components) {
        public LiveEntity {
            tags = List.copyOf(tags);
            components = List.copyOf(components);
        }

        /** The list label: index, name and tags, as in the game's F1 Entities panel. */
        public String label() {
            StringBuilder b = new StringBuilder().append(entity & 0xFFFFF);
            if (name != null) {
                b.append(' ').append(name);
            }
            for (String t : tags) {
                b.append(" #").append(t);
            }
            return b.toString();
        }
    }

    /** A scene entity id, or why there is none. */
    public record Match(String entityId, String reason) {
    }

    /** The edited scene, or why nothing was applied. */
    public record Applied(EcsSceneDocument document, String reason) {
    }

    private boolean stateKnown;
    private boolean paused;
    private float timeScale = 1f;
    private List<LiveEntity> entities = List.of();
    private boolean truncated;
    private int selected = NONE;
    private String selectedName;
    private Map<String, String> values = Map.of();
    private boolean valuesReceived;
    private String problem;
    private List<SystemPipelineModel.PhaseRow> pipeline;
    private String pipelineError;

    /** Takes one message from the game. */
    public void handle(LinkMessage m) {
        JsonValue body = m.body();
        if (body.has("paused")) {
            stateKnown = true;
            paused = body.getBoolean("paused", paused);
            timeScale = body.getFloat("timeScale", timeScale);
        }
        switch (m.type()) {
            case "entities" -> {
                List<LiveEntity> list = new ArrayList<>();
                JsonValue array = body.get("list");
                for (JsonValue e = array == null ? null : array.child; e != null; e = e.next) {
                    list.add(new LiveEntity(e.getInt("entity", NONE), e.has("name") && !e.get("name").isNull()
                            ? e.getString("name") : null, strings(e.get("tags")), strings(e.get("components"))));
                }
                entities = List.copyOf(list);
                truncated = body.getBoolean("truncated", false);
            }
            case "components" -> {
                if (body.getInt("entity", NONE) != selected || selected == NONE) {
                    return;   // an answer for an entity no longer shown
                }
                JsonValue name = body.get("name");
                selectedName = name == null || name.isNull() ? null : name.asString();
                Map<String, String> map = new LinkedHashMap<>();
                JsonValue v = body.get("values");
                for (JsonValue c = v == null ? null : v.child; c != null; c = c.next) {
                    map.put(c.name, TypedFieldEditor.json(c));
                }
                values = map;
                valuesReceived = true;
                problem = null;
            }
            case "systems" -> {
                try {
                    pipeline = SystemPipelineModel.fromLink(body);
                    pipelineError = null;
                } catch (IllegalArgumentException e) {
                    pipelineError = e.getMessage();   // the last good list stays
                }
            }
            case "error" -> problem = body.getString("reason", "the game reported an error");
            default -> {
                // hello and ok carry only the state read above
            }
        }
    }

    private static List<String> strings(JsonValue array) {
        List<String> out = new ArrayList<>();
        for (JsonValue s = array == null ? null : array.child; s != null; s = s.next) {
            out.add(s.asString());
        }
        return out;
    }

    /** Shows a live entity in the Inspector ({@link #NONE} for none); its values arrive with the next snapshot. */
    public void select(int entity) {
        if (entity == selected) {
            return;
        }
        selected = entity;
        values = Map.of();
        valuesReceived = false;
        problem = null;
        selectedName = null;
        for (LiveEntity e : entities) {
            if (e.entity() == entity) {
                selectedName = e.name();
            }
        }
    }

    /** Forgets the game: called when the link closes. */
    public void reset() {
        stateKnown = false;
        paused = false;
        timeScale = 1f;
        entities = List.of();
        truncated = false;
        pipeline = null;
        pipelineError = null;
        select(NONE);
    }

    /** The game's systems by phase (F-052), or null before the first answer. */
    List<SystemPipelineModel.PhaseRow> pipeline() {
        return pipeline;
    }

    /** Why the last systems answer could not be read, or null. */
    String pipelineError() {
        return pipelineError;
    }

    public boolean paused() {
        return paused;
    }

    public float timeScale() {
        return timeScale;
    }

    public List<LiveEntity> entities() {
        return entities;
    }

    public boolean truncated() {
        return truncated;
    }

    public int selected() {
        return selected;
    }

    public String selectedName() {
        return selectedName;
    }

    /** The selected entity's components: data name to JSON payload, in the game's order. */
    public Map<String, String> values() {
        return values;
    }

    public boolean valuesReceived() {
        return valuesReceived;
    }

    /** The game's last error answer (for example "entity 12 is gone"), or null. */
    public String problem() {
        return problem;
    }

    /** The status bar text for a link state. */
    public String status(GameLink.State state) {
        return switch (state) {
            case WAITING -> "Link not connected";
            case LOST -> "Link lost";
            case CLOSED -> "";
            case CONNECTED -> !stateKnown ? "Linked"
                    : paused ? "Linked · paused"
                    : String.format(Locale.ROOT, "Linked · running ×%.1f", timeScale);
        };
    }

    /** The scene entity a live entity applies to: the only one with the same name. */
    public static Match match(EcsSceneDocument scene, String liveName) {
        if (liveName == null || liveName.isBlank()) {
            return new Match(null, "the live entity has no name");
        }
        List<String> ids = new ArrayList<>();
        for (EcsSceneDocument.EntityDocument e : scene.entities()) {
            if (liveName.equals(e.name())) {
                ids.add(e.id());
            }
        }
        if (ids.isEmpty()) {
            return new Match(null, "no scene entity is named " + liveName);
        }
        if (ids.size() > 1) {
            return new Match(null, ids.size() + " scene entities are named " + liveName);
        }
        return new Match(ids.get(0), null);
    }

    /**
     * Writes a live component's values into a scene entity. Transform applies its position to the entity's placement
     * (the scene stores no other Transform fields). Other components need the component schema: fields the runtime
     * can set from data and whose live value differs from the scene's (its payload, else the prefab's, else the
     * default) are written; the component is added to the entity when it only came from the prefab.
     *
     * @param schema the game's component schema, or null
     */
    public static Applied apply(EcsSceneDocument scene, ComponentSchemaDocument schema, String entityId,
            String component, String liveJson) {
        EcsSceneDocument.EntityDocument entity = scene.entity(entityId);
        if (entity == null) {
            return new Applied(null, "the scene entity is gone");
        }
        JsonValue live = new JsonReader().parse(liveJson);
        if (TRANSFORM.equals(component)) {
            JsonValue position = live.get("position");
            float[] xy = position == null || !position.isArray() || position.size != 2 ? null : position.asFloatArray();
            if (xy == null) {
                return new Applied(null, "the live Transform has no position");
            }
            if (near(xy[0], entity.x()) && near(xy[1], entity.y())) {
                return new Applied(null, "the scene already has this position");
            }
            return new Applied(scene.updatePlacement(entityId, entity.prefab(), xy[0], xy[1]), null);
        }
        Optional<ComponentSchemaDocument.ComponentTypeSchema> type = schema == null ? Optional.empty()
                : schema.component(component);
        if (type.isEmpty()) {
            return new Applied(null, schema == null ? "there is no component schema"
                    : "the component schema does not know " + component);
        }
        boolean present = entity.components().containsKey(component);
        String payload = present ? entity.components().get(component) : "{}";
        String prefabPayload = schema.prefabComponents(entity.prefab()).get(component);
        int changed = 0;
        for (TypedFieldEditor.Row row : TypedFieldEditor.rows(type.get(), payload, prefabPayload)) {
            if (row.unknown() || !row.field().supported()) {
                continue;
            }
            JsonValue value = live.get(row.name());
            if (value == null || TypedFieldEditor.check(row.field(), value) != null
                    || same(row.valueJson(), value)) {
                continue;
            }
            payload = TypedFieldEditor.set(payload, row.name(), TypedFieldEditor.json(value));
            changed++;
        }
        if (changed == 0) {
            return new Applied(null, "the scene already has these values");
        }
        EcsSceneDocument updated = present ? scene : scene.addComponent(entityId, component);
        return new Applied(updated.updateComponent(entityId, component, payload), null);
    }

    /** A vector as a two-number array, or null when the value is not one. */
    private static JsonValue vector(JsonValue v) {
        if (v.isArray() && v.size == 2 && v.child.isNumber() && v.child.next.isNumber()) {
            return v;
        }
        if (v.isObject() && v.size == 2 && v.has("x") && v.has("y") && v.get("x").isNumber() && v.get("y").isNumber()) {
            JsonValue array = new JsonValue(JsonValue.ValueType.array);
            array.addChild(new JsonValue(v.getDouble("x")));
            array.addChild(new JsonValue(v.getDouble("y")));
            return array;
        }
        return null;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) <= 1e-4f * Math.max(1f, Math.abs(a));
    }

    /** Whether a scene value (JSON text) equals a live value: numbers within float precision, colours ignoring case. */
    static boolean same(String sceneJson, JsonValue live) {
        JsonValue scene;
        try {
            scene = sceneJson == null ? null : new JsonReader().parse(sceneJson);
        } catch (RuntimeException e) {
            return false;
        }
        return scene != null && same(scene, live);
    }

    private static boolean same(JsonValue a, JsonValue b) {
        JsonValue av = vector(a);
        JsonValue bv = vector(b);
        if (av != null && bv != null && (av != a || bv != b)) {
            return same(av, bv);   // {x, y} and [x, y] are the same vector
        }
        if (a.isNumber() && b.isNumber()) {
            double x = a.asDouble();
            double y = b.asDouble();
            return Math.abs(x - y) <= 1e-5 * Math.max(1.0, Math.abs(x));
        }
        if (a.isString() && b.isString()) {
            return a.asString().startsWith("#") ? a.asString().equalsIgnoreCase(b.asString())
                    : a.asString().equals(b.asString());
        }
        if (a.isBoolean() && b.isBoolean()) {
            return a.asBoolean() == b.asBoolean();
        }
        if (a.isNull() || b.isNull()) {
            return a.isNull() && b.isNull();
        }
        if (a.isArray() && b.isArray()) {
            if (a.size != b.size) {
                return false;
            }
            for (JsonValue x = a.child, y = b.child; x != null; x = x.next, y = y.next) {
                if (!same(x, y)) {
                    return false;
                }
            }
            return true;
        }
        if (a.isObject() && b.isObject()) {
            if (a.size != b.size) {
                return false;
            }
            for (JsonValue x = a.child; x != null; x = x.next) {
                JsonValue y = b.get(x.name);
                if (y == null || !same(x, y)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
