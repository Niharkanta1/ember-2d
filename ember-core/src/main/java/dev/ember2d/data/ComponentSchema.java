package dev.ember2d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonValue.ValueType;
import com.badlogic.gdx.utils.JsonWriter.OutputType;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.reflect.ClassReflection;
import com.badlogic.gdx.utils.reflect.ReflectionException;
import dev.ember2d.core.PublicApi;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes a game's component schema for the editor (F-049): every registered component with each settable field's
 * name, kind, enum values and default, plus the components of every prefab. Unlike {@link TiledTypes} it writes every
 * field kind. A development tool, run by the root {@code componentSchema -Pgame=<path>} task:
 * {@code java dev.ember2d.data.ComponentSchema com.example.MyComponents assets build/ember/component-schema.json}.
 * The file is a build output: not an asset and not shipped.
 */
@PublicApi
public final class ComponentSchema {

    /** The schema file format version the editor accepts. */
    public static final int VERSION = 1;

    private ComponentSchema() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: ComponentSchema <ComponentSetup class> <assets dir> <output file>");
        }
        ComponentRegistry registry = new ComponentRegistry();
        setup(args[0]).register(registry);
        Map<String, JsonValue> prefabs = Map.of();
        if (new File(args[1], "manifest.json").isFile()) {
            try {
                prefabs = TiledTypes.readPrefabs(args[1]);
            } catch (PrefabException e) {
                System.out.println("warning: prefabs left out of the schema: " + e.getMessage());
                for (String problem : e.problems()) {
                    System.out.println("warning:   " + problem);
                }
            }
        }
        File out = new File(args[2]).getAbsoluteFile();
        File dir = out.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Cannot create " + dir);
        }
        try (Writer w = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8)) {
            w.write(toJson(args[0], registry, prefabs));
        }
        System.out.println("Wrote " + registry.names().size() + " component(s) and " + prefabs.size()
                + " prefab(s) to " + out);
    }

    /**
     * The schema JSON.
     *
     * @param setup the setup class name, recorded for display
     * @param prefabs prefab ID to its parsed file (written sorted by ID)
     */
    public static String toJson(String setup, ComponentRegistry registry, Map<String, JsonValue> prefabs) {
        JsonValue root = new JsonValue(ValueType.object);
        root.addChild("version", new JsonValue(VERSION));
        root.addChild("setup", new JsonValue(setup));
        JsonValue components = new JsonValue(ValueType.array);
        for (String name : registry.names()) {
            components.addChild(component(registry.type(name)));
        }
        root.addChild("components", components);
        JsonValue prefabsOut = new JsonValue(ValueType.object);
        for (Map.Entry<String, JsonValue> e : new TreeMap<>(prefabs).entrySet()) {
            JsonValue comps = e.getValue().get("components");
            prefabsOut.addChild(e.getKey(), comps != null && comps.isObject() ? copy(comps)
                    : new JsonValue(ValueType.object));
        }
        root.addChild("prefabs", prefabsOut);
        return root.prettyPrint(OutputType.json, 0) + "\n";
    }

    private static JsonValue component(ComponentRegistry.Type type) {
        JsonValue c = new JsonValue(ValueType.object);
        c.addChild("name", new JsonValue(type.name));
        JsonValue fields = new JsonValue(ValueType.array);
        Object instance = type.create();
        for (FieldSetter field : type.fields.values()) {
            JsonValue f = new JsonValue(ValueType.object);
            f.addChild("name", new JsonValue(field.name));
            f.addChild("kind", new JsonValue(field.kind.name()));
            if (field.kind == FieldSetter.Kind.ENUM) {
                JsonValue values = new JsonValue(ValueType.array);
                for (Object constant : field.type.getEnumConstants()) {
                    values.addChild(new JsonValue(((Enum<?>) constant).name()));
                }
                f.addChild("values", values);
            }
            f.addChild("default", value(field.kind, field.get(instance)));
            fields.addChild(f);
        }
        for (Map.Entry<String, String> e : type.unsupported.entrySet()) {
            JsonValue f = new JsonValue(ValueType.object);
            f.addChild("name", new JsonValue(e.getKey()));
            f.addChild("kind", new JsonValue("UNSUPPORTED"));
            f.addChild("type", new JsonValue(e.getValue()));
            fields.addChild(f);
        }
        c.addChild("fields", fields);
        return c;
    }

    /** A field value in the JSON form prefabs and scene files use. */
    static JsonValue value(FieldSetter.Kind kind, Object v) {
        if (v == null) {
            return new JsonValue(ValueType.nullValue);
        }
        switch (kind) {
            case INT, LONG:
                return new JsonValue(((Number) v).longValue());
            case FLOAT:
                return number(Double.parseDouble(Float.toString((Float) v)));
            case DOUBLE:
                return number((Double) v);
            case BOOLEAN:
                return new JsonValue((Boolean) v);
            case STRING:
                return new JsonValue((String) v);
            case ENUM:
                return new JsonValue(((Enum<?>) v).name());
            case COLOR:
                return new JsonValue("#" + ((Color) v).toString());
            case VECTOR2: {
                Vector2 vec = (Vector2) v;
                JsonValue a = new JsonValue(ValueType.array);
                a.addChild(floatValue(vec.x));
                a.addChild(floatValue(vec.y));
                return a;
            }
            case RECTANGLE: {
                Rectangle r = (Rectangle) v;
                JsonValue o = new JsonValue(ValueType.object);
                o.addChild("x", floatValue(r.x));
                o.addChild("y", floatValue(r.y));
                o.addChild("width", floatValue(r.width));
                o.addChild("height", floatValue(r.height));
                return o;
            }
            case FLOATS: {
                JsonValue a = new JsonValue(ValueType.array);
                for (float f : (float[]) v) {
                    a.addChild(floatValue(f));
                }
                return a;
            }
            case STRING_MAP: {
                JsonValue o = new JsonValue(ValueType.object);
                for (ObjectMap.Entry<?, ?> e : (ObjectMap<?, ?>) v) {
                    o.addChild(String.valueOf(e.key), new JsonValue(String.valueOf(e.value)));
                }
                return o;
            }
            default:
                // ENTITY_REF (set from Tiled or code only) and MATERIAL_PARAMS (edited as raw JSON): no default shown
                return new JsonValue(ValueType.nullValue);
        }
    }

    private static JsonValue floatValue(float f) {
        return number(Double.parseDouble(Float.toString(f)));
    }

    private static JsonValue number(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? new JsonValue((long) v) : new JsonValue(v);
    }

    private static JsonValue copy(JsonValue v) {
        return new com.badlogic.gdx.utils.JsonReader().parse(v.toJson(OutputType.json));
    }

    private static ComponentSetup setup(String className) {
        try {
            Class<?> type = ClassReflection.forName(className);
            Object setup = ClassReflection.newInstance(type);
            if (!(setup instanceof ComponentSetup s)) {
                throw new IllegalArgumentException(className + " does not implement " + ComponentSetup.class.getName());
            }
            return s;
        } catch (ReflectionException e) {
            throw new IllegalArgumentException("Cannot create " + className + " (needs a public no-argument "
                    + "constructor)", e);
        }
    }
}
