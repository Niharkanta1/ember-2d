package dev.ember2d.editor.map;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rows of the object inspector (F-074), without ImGui: the fields of the object's prefab, typed by the component
 * schema and named {@code Component.field} as {@code MapSpawner} reads them, and the object's other custom properties.
 * A field the object already sets (as {@code Component.field}, as a bare field name, or through a class property named
 * after the component) shows that value; otherwise the prefab's value is the hint.
 */
final class ObjectInspector {

    /** Properties the runtime reads itself (MapSpawner's reserved names that can be custom properties). */
    static final Set<String> GATING = Set.of("genId", "requires", "grants", "consumes");

    /**
     * A prefab field.
     *
     * @param key the property name the value is written as (the existing one, else {@code Component.field})
     * @param tiledType the Tiled property type the field takes ("int", "float", "bool", "string", "color" or
     *        "object" for references picked on the canvas)
     * @param value the value the object sets, or null
     * @param prefabValue the prefab's (or the field's default) value, or null
     * @param problem why the field cannot be set from Tiled here, or null
     * @param fromClass whether the object sets it through a class property (shown, edited in Tiled)
     */
    record FieldRow(String component, String field, String key, String kind, String tiledType, List<String> values,
                    String value, String prefabValue, String problem, boolean fromClass) {
        boolean set() {
            return value != null;
        }
    }

    /** A custom property that is not a prefab field. */
    record CustomRow(String name, String type, String value) {
    }

    record Rows(List<FieldRow> fields, List<CustomRow> custom, String problem) {
    }

    private ObjectInspector() {
    }

    /** The Tiled property type for a schema field kind, or null when Tiled cannot set it. */
    static String tiledType(String kind) {
        return switch (kind) {
            case "INT", "LONG" -> "int";
            case "FLOAT", "DOUBLE" -> "float";
            case "BOOLEAN" -> "bool";
            case "STRING", "ENUM" -> "string";
            case "COLOR" -> "color";
            case "ENTITY_REF", "VECTOR2", "RECTANGLE", "FLOATS" -> "object";
            default -> null;
        };
    }

    /**
     * The inspector rows for an object.
     *
     * @param schema the game's component schema, or null (then every property is a custom row)
     */
    static Rows rows(MapObjectData object, ComponentSchemaDocument schema) {
        Map<String, MapObjectData.TypedValue> props = object.properties();
        Set<String> used = new LinkedHashSet<>();
        List<FieldRow> fields = new ArrayList<>();
        String problem = null;
        if (object.type().isEmpty()) {
            problem = null;
        } else if (schema == null) {
            problem = "No component schema: build it (Refresh in the Inspector) to see the prefab's fields";
        } else {
            Map<String, String> payloads = schema.prefabComponents(object.type());
            if (payloads.isEmpty()) {
                problem = "\"" + object.type() + "\" is not a prefab of this game";
            }
            Map<String, Integer> bareCount = new HashMap<>();
            for (String component : payloads.keySet()) {
                schema.component(component).ifPresent(c -> c.fields().forEach(
                        f -> bareCount.merge(f.name(), 1, Integer::sum)));
            }
            for (Map.Entry<String, String> payload : payloads.entrySet()) {
                String component = payload.getKey();
                var type = schema.component(component);
                if (type.isEmpty()) {
                    continue;
                }
                JsonValue prefabJson = parse(payload.getValue());
                boolean classProp = props.containsKey(component) && "class".equals(props.get(component).type());
                if (classProp) {
                    used.add(component);
                }
                for (ComponentSchemaDocument.FieldSchema f : type.get().fields()) {
                    String full = component + "." + f.name();
                    String key = full;
                    MapObjectData.TypedValue current = props.get(full);
                    if (current == null && bareCount.getOrDefault(f.name(), 0) == 1
                            && !MapObjectData.RESERVED.contains(f.name()) && props.containsKey(f.name())) {
                        key = f.name();
                        current = props.get(key);
                    }
                    if (current != null) {
                        used.add(key);
                    }
                    String tiled = f.supported() ? tiledType(f.kind()) : null;
                    String why = tiled == null ? "set in code or the prefab (" + (f.type() == null ? f.kind()
                            : f.type()) + ")" : null;
                    String prefabValue = valueText(prefabJson == null ? null : prefabJson.get(f.name()));
                    if (prefabValue == null && f.defaultJson() != null) {
                        prefabValue = valueText(parse(f.defaultJson()));
                    }
                    fields.add(new FieldRow(component, f.name(), key, f.kind(), tiled, f.values(),
                            current == null ? null : current.value(), prefabValue, why,
                            current == null && classProp));
                }
            }
        }
        List<CustomRow> custom = new ArrayList<>();
        for (Map.Entry<String, MapObjectData.TypedValue> p : props.entrySet()) {
            if (!used.contains(p.getKey())) {
                custom.add(new CustomRow(p.getKey(), p.getValue().type(), p.getValue().value()));
            }
        }
        return new Rows(fields, custom, problem);
    }

    /**
     * Checks a value for a field row as the runtime would take it; returns the value to write.
     *
     * @throws IllegalArgumentException with the reason
     */
    static String check(FieldRow row, String value) {
        if (row.problem() != null) {
            throw new IllegalArgumentException(row.component() + "." + row.field() + " cannot be set here: "
                    + row.problem());
        }
        String out = ObjectLayerOps.check(row.tiledType(), value);
        if (row.kind().equals("ENUM") && !row.values().contains(out)) {
            throw new IllegalArgumentException("Expected one of " + String.join(", ", row.values()));
        }
        if (row.kind().equals("INT")) {
            long v = Long.parseLong(out);
            if (v < Integer.MIN_VALUE || v > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Out of range for an int: " + value);
            }
        }
        if (row.tiledType().equals("object") && Integer.parseInt(out) <= 0) {
            throw new IllegalArgumentException("Pick an object on the canvas");
        }
        return out;
    }

    /** The sprite a prefab draws with: its region id and origin (pixels), or null. */
    record SpriteInfo(String regionId, float originX, float originY, boolean flipX, boolean flipY) {
    }

    static SpriteInfo sprite(ComponentSchemaDocument schema, String prefab) {
        if (schema == null || prefab == null || prefab.isEmpty()) {
            return null;
        }
        JsonValue sprite = parse(schema.prefabComponents(prefab).get("Sprite"));
        if (sprite == null || !sprite.isObject()) {
            return null;
        }
        String region = sprite.getString("regionId", null);
        if (region == null || region.isBlank()) {
            return null;
        }
        float[] origin = TypedFieldEditor.vectorOf(sprite.get("origin") == null ? null
                : TypedFieldEditor.json(sprite.get("origin")));
        return new SpriteInfo(region, origin == null ? 0f : origin[0], origin == null ? 0f : origin[1],
                sprite.getBoolean("flipX", false), sprite.getBoolean("flipY", false));
    }

    private static JsonValue parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return new JsonReader().parse(json);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String valueText(JsonValue v) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isString()) {
            return v.asString();
        }
        if (v.isNumber() || v.isBoolean()) {
            String s = v.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json);
            return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
        }
        return TypedFieldEditor.json(v);
    }
}
