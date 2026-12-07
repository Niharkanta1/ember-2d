package dev.ember2d.editor.scene;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Typed component fields without UI (F-049): turns a component's JSON payload and its schema into field rows (value,
 * set or default, error), and one edited field back into a new payload. Fields that are not edited keep their JSON
 * value; unknown fields are reported, never dropped. The value checks follow what the runtime's field setter accepts.
 */
public final class TypedFieldEditor {

    /**
     * One row. {@code field} is null for a field the schema does not know. {@code valueJson} is the payload's value
     * when {@code set}, otherwise the default (the prefab's value, else the component's).
     */
    public record Row(String name, ComponentSchemaDocument.FieldSchema field, String valueJson, boolean set,
                      String error) {
        public boolean unknown() {
            return field == null;
        }
    }

    private TypedFieldEditor() {
    }

    /**
     * The rows for a component: every schema field in order, then the payload's unknown fields.
     *
     * @param prefabPayloadJson the prefab's payload for this component, or null
     * @throws IllegalArgumentException if a payload is not a JSON object
     */
    public static List<Row> rows(ComponentSchemaDocument.ComponentTypeSchema schema, String payloadJson,
            String prefabPayloadJson) {
        Map<String, JsonValue> payload = members(payloadJson);
        Map<String, JsonValue> prefab = prefabPayloadJson == null ? Map.of() : members(prefabPayloadJson);
        List<Row> rows = new ArrayList<>();
        for (ComponentSchemaDocument.FieldSchema field : schema.fields()) {
            JsonValue value = payload.get(field.name());
            if (value != null) {
                rows.add(new Row(field.name(), field, json(value), true, check(field, value)));
            } else {
                JsonValue inherited = prefab.get(field.name());
                rows.add(new Row(field.name(), field, inherited != null ? json(inherited) : field.defaultJson(), false,
                        null));
            }
        }
        for (Map.Entry<String, JsonValue> e : payload.entrySet()) {
            if (schema.field(e.getKey()).isEmpty()) {
                rows.add(new Row(e.getKey(), null, json(e.getValue()), true,
                        "Unknown field '" + e.getKey() + "' in " + schema.name()));
            }
        }
        return rows;
    }

    /** The payload with {@code field} set to {@code valueJson} (added at the end when new). Other fields keep their values. */
    public static String set(String payloadJson, String field, String valueJson) {
        Objects.requireNonNull(field, "field");
        JsonValue value = parse(valueJson, "value of " + field);
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonValue> e : members(payloadJson).entrySet()) {
            out.put(e.getKey(), json(e.getValue()));
        }
        out.put(field, json(value));
        return object(out);
    }

    /** The payload without {@code field}, so the default applies again. */
    public static String reset(String payloadJson, String field) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonValue> e : members(payloadJson).entrySet()) {
            if (!e.getKey().equals(field)) {
                out.put(e.getKey(), json(e.getValue()));
            }
        }
        return object(out);
    }

    /**
     * Every field problem in a scene: unknown components and fields, and values the runtime would reject. Each
     * message names the entity, component and field.
     */
    public static List<String> problems(ComponentSchemaDocument schema, EcsSceneDocument document) {
        List<String> problems = new ArrayList<>();
        for (EcsSceneDocument.EntityDocument entity : document.entities()) {
            String who = "Entity " + (entity.name() == null || entity.name().isBlank() ? entity.id() : entity.name());
            for (Map.Entry<String, String> c : entity.components().entrySet()) {
                Optional<ComponentSchemaDocument.ComponentTypeSchema> type = schema.component(c.getKey());
                if (type.isEmpty()) {
                    problems.add(who + ": unknown component '" + c.getKey() + "'");
                    continue;
                }
                try {
                    for (Row row : rows(type.get(), c.getValue(), null)) {
                        if (row.error() != null) {
                            problems.add(who + ": " + (row.unknown() ? row.error()
                                    : c.getKey() + "." + row.name() + ": " + row.error()));
                        }
                    }
                } catch (IllegalArgumentException e) {
                    problems.add(who + ": " + c.getKey() + ": " + e.getMessage());
                }
            }
        }
        return problems;
    }

    /** Null when the runtime would accept {@code value} for the field, else the reason. */
    public static String check(ComponentSchemaDocument.FieldSchema field, JsonValue value) {
        String kind = field.kind();
        if (!field.supported()) {
            return "cannot be set from data (" + (field.type() == null ? "unsupported type" : field.type()) + ")";
        }
        if (value.isNull()) {
            return switch (kind) {
                case "INT", "LONG", "FLOAT", "DOUBLE", "BOOLEAN" -> "must not be null";
                default -> null;
            };
        }
        return switch (kind) {
            case "INT", "LONG" -> value.isNumber() && value.asDouble() == Math.rint(value.asDouble()) ? null
                    : "expected a whole number";
            case "FLOAT", "DOUBLE" -> value.isNumber() ? null : "expected a number";
            case "BOOLEAN" -> value.isBoolean() ? null : "expected true or false";
            case "STRING" -> value.isString() ? null : "expected a string";
            case "ENUM" -> value.isString() && field.values().contains(value.asString()) ? null
                    : "expected one of " + String.join(", ", field.values());
            case "COLOR" -> colorOf(json(value)) != null ? null : "expected \"#RRGGBB\", \"#RRGGBBAA\" or {r, g, b, a}";
            case "VECTOR2" -> vectorOf(json(value)) != null ? null : "expected [x, y] or {x, y}";
            case "RECTANGLE" -> rectangleOf(json(value)) != null ? null : "expected {x, y, width, height}";
            case "FLOATS" -> floatsOf(json(value)) != null ? null : "expected an array of numbers";
            case "ENTITY_REF" -> "set from a Tiled object reference or code; scene data cannot express it";
            case "MATERIAL_PARAMS" -> value.isObject() ? null : "expected an object of uniform values";
            case "STRING_MAP" -> stringMapOk(value) ? null : "expected an object of strings";
            default -> "unknown field kind " + kind;
        };
    }

    // ---- values for widgets ----

    /** {r, g, b, a} in 0..1 from a hex string or object, or null. */
    public static float[] colorOf(String json) {
        JsonValue v = tryParse(json);
        if (v == null) {
            return null;
        }
        if (v.isString()) {
            String h = v.asString().startsWith("#") ? v.asString().substring(1) : v.asString();
            if (!h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
                return null;
            }
            float[] c = new float[] {0f, 0f, 0f, 1f};
            for (int i = 0; i < h.length() / 2; i++) {
                c[i] = Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16) / 255f;
            }
            return c;
        }
        if (v.isObject() && allNumbers(v)) {
            return new float[] {v.getFloat("r", 0f), v.getFloat("g", 0f), v.getFloat("b", 0f), v.getFloat("a", 1f)};
        }
        return null;
    }

    static String colorJson(float[] rgba) {
        return String.format(Locale.ROOT, "\"#%02x%02x%02x%02x\"", channel(rgba[0]), channel(rgba[1]),
                channel(rgba[2]), channel(rgba[3]));
    }

    public static float[] vectorOf(String json) {
        JsonValue v = tryParse(json);
        if (v == null) {
            return null;
        }
        if (v.isArray() && v.size == 2 && v.get(0).isNumber() && v.get(1).isNumber()) {
            return new float[] {v.get(0).asFloat(), v.get(1).asFloat()};
        }
        if (v.isObject() && allNumbers(v)) {
            return new float[] {v.getFloat("x", 0f), v.getFloat("y", 0f)};
        }
        return null;
    }

    static String vectorJson(float[] xy) {
        return "[" + number(xy[0]) + ", " + number(xy[1]) + "]";
    }

    static float[] rectangleOf(String json) {
        JsonValue v = tryParse(json);
        if (v == null || !v.isObject() || !allNumbers(v)) {
            return null;
        }
        return new float[] {v.getFloat("x", 0f), v.getFloat("y", 0f), v.getFloat("width", 0f),
                v.getFloat("height", 0f)};
    }

    static String rectangleJson(float[] r) {
        return "{\"x\": " + number(r[0]) + ", \"y\": " + number(r[1]) + ", \"width\": " + number(r[2])
                + ", \"height\": " + number(r[3]) + "}";
    }

    static float[] floatsOf(String json) {
        JsonValue v = tryParse(json);
        if (v == null || !v.isArray()) {
            return null;
        }
        float[] out = new float[v.size];
        int i = 0;
        for (JsonValue e = v.child; e != null; e = e.next) {
            if (!e.isNumber()) {
                return null;
            }
            out[i++] = e.asFloat();
        }
        return out;
    }

    static String floatsJson(float[] values) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            b.append(i == 0 ? "" : ", ").append(number(values[i]));
        }
        return b.append(']').toString();
    }

    /** A JSON number: whole values without a fraction, others as the float prints. */
    static String number(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Float.toString((float) value);
    }

    /** A JSON string literal. */
    static String string(String text) {
        return JsonWriter.OutputType.json.quoteValue(text);
    }

    /** The plain value of a JSON string or number for a text widget ("" for null). */
    static String text(String json) {
        JsonValue v = tryParse(json);
        if (v == null || v.isNull()) {
            return "";
        }
        return v.isString() ? v.asString() : json;
    }

    static double numberOf(String json) {
        JsonValue v = tryParse(json);
        return v != null && v.isNumber() ? v.asDouble() : 0d;
    }

    static boolean booleanOf(String json) {
        JsonValue v = tryParse(json);
        return v != null && v.isBoolean() && v.asBoolean();
    }

    // ---- helpers ----

    private static int channel(float f) {
        return Math.max(0, Math.min(255, Math.round(f * 255f)));
    }

    private static boolean allNumbers(JsonValue object) {
        for (JsonValue c = object.child; c != null; c = c.next) {
            if (!c.isNumber()) {
                return false;
            }
        }
        return true;
    }

    private static boolean stringMapOk(JsonValue value) {
        if (!value.isObject()) {
            return false;
        }
        for (JsonValue c = value.child; c != null; c = c.next) {
            if (!c.isString()) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, JsonValue> members(String payloadJson) {
        JsonValue root = parse(payloadJson, "component data");
        if (!root.isObject()) {
            throw new IllegalArgumentException("Component data must be a JSON object.");
        }
        Map<String, JsonValue> out = new LinkedHashMap<>();
        for (JsonValue c = root.child; c != null; c = c.next) {
            out.put(c.name, c);
        }
        return out;
    }

    private static JsonValue parse(String json, String what) {
        try {
            JsonValue v = new JsonReader().parse(json == null ? "" : json);
            if (v == null) {
                throw new IllegalArgumentException("Empty " + what);
            }
            return v;
        } catch (SerializationException e) {
            throw new IllegalArgumentException("Invalid JSON in " + what + ": " + e.getMessage(), e);
        }
    }

    private static JsonValue tryParse(String json) {
        try {
            return json == null ? null : new JsonReader().parse(json);
        } catch (SerializationException e) {
            return null;
        }
    }

    /** JSON text of a value; {@code JsonValue.toJson} leaves a top-level string unquoted. */
    public static String json(JsonValue value) {
        return value.isString() ? string(value.asString()) : value.toJson(JsonWriter.OutputType.json);
    }

    private static String object(Map<String, String> members) {
        StringBuilder b = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : members.entrySet()) {
            b.append(first ? "" : ", ").append(string(e.getKey())).append(": ").append(e.getValue());
            first = false;
        }
        return b.append('}').toString();
    }
}
