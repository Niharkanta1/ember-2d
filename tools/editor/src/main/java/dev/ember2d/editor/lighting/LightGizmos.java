package dev.ember2d.editor.lighting;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.JsonNumbers;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightType;
import dev.ember2d.light.OccluderShape;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Scene View's light and occluder gizmos (F-060), as plain math: where each light and occluder is in the world
 * (from a {@link LightingWorld}, so prefab and scene values are merged as the game merges them), the drag handles of
 * one entity, and the component fields a handle drag sets. Positions follow the runtime: a light's offset turns with
 * the entity's rotation and a spotlight's direction does with {@code followRotation}; occluder shapes turn with the
 * rotation and are not scaled.
 */
public final class LightGizmos {

    /** World units a Ctrl-drag snaps sizes to. */
    public static final float SNAP_UNITS = 0.25f;
    /** Degrees a Ctrl-drag snaps angles to. */
    public static final float SNAP_DEGREES = 5f;
    /** The smallest radius or box side a handle sets. */
    static final float MIN_SIZE = 0.05f;
    /** Entity names the Add actions use. */
    public static final String LIGHT_NAME = "Light";
    public static final String OCCLUDER_NAME = "Occluder";

    /** What a handle changes. */
    public enum Handle {
        /** A light's radius (point: to the right); a spotlight's tip, which also turns it ({@code angle}). */
        RADIUS,
        /** A spotlight's {@code outerAngle} (half angle). */
        OUTER,
        /** A spotlight's {@code innerAngle} (half angle). */
        INNER,
        /** A box occluder's top-right corner ({@code box} width and height). */
        BOX_CORNER,
        /** A circle occluder's {@code radius}. */
        CIRCLE_RADIUS
    }

    /** One light in world space; {@code direction} already includes the entity rotation when it follows it. */
    public record LightGizmo(String entityId, LightType type, float x, float y, float rotation, float direction,
            float radius, float sourceRadius, float innerAngle, float outerAngle, boolean enabled, Color color) {
    }

    /** One occluder: its entity position and rotation, its local values and its world outline. */
    public record OccluderGizmo(String entityId, OccluderShape shape, float x, float y, float rotation, Rectangle box,
            float radius, float[] outline, boolean closed, boolean enabled) {
    }

    /** A drag handle at a world point. */
    public record HandlePoint(String entityId, Handle handle, float x, float y) {
    }

    /** The gizmos of one world, in scene order. */
    public record Gizmos(List<LightGizmo> lights, List<OccluderGizmo> occluders) {
        public static final Gizmos NONE = new Gizmos(List.of(), List.of());

        public LightGizmo light(String entityId) {
            return lights.stream().filter(l -> l.entityId().equals(entityId)).findFirst().orElse(null);
        }

        public OccluderGizmo occluder(String entityId) {
            return occluders.stream().filter(o -> o.entityId().equals(entityId)).findFirst().orElse(null);
        }
    }

    private LightGizmos() {
    }

    /** The lights and occluders of a preview world. */
    public static Gizmos of(LightingWorld lighting) {
        World world = lighting.world();
        List<LightGizmo> lights = new ArrayList<>();
        List<OccluderGizmo> occluders = new ArrayList<>();
        for (Map.Entry<String, Integer> e : lighting.entities().entrySet()) {
            int entity = e.getValue();
            Transform t = world.get(entity, Transform.class);
            if (t == null) {
                continue;
            }
            float px = t.position.x;
            float py = t.position.y;
            float rotation = t.rotation;
            Light light = world.get(entity, Light.class);
            if (light != null) {
                float[] offset = rotate(light.offset.x, light.offset.y, rotation);
                float direction = light.angle + (light.followRotation ? rotation : 0f);
                lights.add(new LightGizmo(e.getKey(), light.type, px + offset[0], py + offset[1],
                        light.followRotation ? rotation : 0f, direction, light.radius, light.sourceRadius,
                        light.innerAngle, light.outerAngle, light.enabled, new Color(light.color)));
            }
            LightOccluder occluder = world.get(entity, LightOccluder.class);
            if (occluder != null) {
                occluders.add(occluder(e.getKey(), occluder, px, py, rotation));
            }
        }
        return new Gizmos(List.copyOf(lights), List.copyOf(occluders));
    }

    static OccluderGizmo occluder(String id, LightOccluder o, float px, float py, float rotation) {
        float[] outline;
        boolean closed = true;
        switch (o.shape) {
            case BOX -> outline = transformed(new float[] {o.box.x, o.box.y, o.box.x + o.box.width, o.box.y,
                    o.box.x + o.box.width, o.box.y + o.box.height, o.box.x, o.box.y + o.box.height}, px, py, rotation);
            case POLYGON, POLYLINE -> {
                closed = o.shape == OccluderShape.POLYGON;
                outline = o.points == null ? new float[0] : transformed(o.points, px, py, rotation);
            }
            default -> {
                int n = 32;
                outline = new float[n * 2];
                for (int i = 0; i < n; i++) {
                    float a = MathUtils.PI2 * i / n;
                    outline[i * 2] = px + MathUtils.cos(a) * o.radius;
                    outline[i * 2 + 1] = py + MathUtils.sin(a) * o.radius;
                }
            }
        }
        return new OccluderGizmo(id, o.shape, px, py, rotation, new Rectangle(o.box), o.radius, outline, closed,
                o.enabled);
    }

    // ---- handles ----

    /** The drag handles of one entity's light and occluder (polygons and polylines have none: edit the points). */
    public static List<HandlePoint> handles(Gizmos gizmos, String entityId) {
        List<HandlePoint> out = new ArrayList<>();
        LightGizmo l = gizmos.light(entityId);
        if (l != null) {
            if (l.type() == LightType.SPOT) {
                out.add(polar(l, Handle.RADIUS, l.direction(), l.radius()));
                out.add(polar(l, Handle.OUTER, l.direction() + l.outerAngle(), l.radius() * 0.85f));
                out.add(polar(l, Handle.INNER, l.direction() + l.innerAngle(), l.radius() * 0.6f));
            } else {
                out.add(polar(l, Handle.RADIUS, 0f, l.radius()));
            }
        }
        OccluderGizmo o = gizmos.occluder(entityId);
        if (o != null) {
            if (o.shape() == OccluderShape.BOX) {
                float[] p = rotate(o.box().x + o.box().width, o.box().y + o.box().height, o.rotation());
                out.add(new HandlePoint(entityId, Handle.BOX_CORNER, o.x() + p[0], o.y() + p[1]));
            } else if (o.shape() == OccluderShape.CIRCLE) {
                out.add(new HandlePoint(entityId, Handle.CIRCLE_RADIUS, o.x() + o.radius(), o.y()));
            }
        }
        return out;
    }

    private static HandlePoint polar(LightGizmo l, Handle handle, float degrees, float distance) {
        return new HandlePoint(l.entityId(), handle, l.x() + MathUtils.cosDeg(degrees) * distance,
                l.y() + MathUtils.sinDeg(degrees) * distance);
    }

    /** The handle nearest to (x, y) within {@code tolerance} world units, or null. */
    public static HandlePoint hit(List<HandlePoint> handles, float x, float y, float tolerance) {
        HandlePoint best = null;
        float bestDistance = tolerance;
        for (HandlePoint h : handles) {
            float d = (float) Math.hypot(h.x() - x, h.y() - y);
            if (d <= bestDistance) {
                best = h;
                bestDistance = d;
            }
        }
        return best;
    }

    // ---- what a drag sets ----

    /** A radius from the centre to the pointer, at least {@link #MIN_SIZE}; snapped to {@link #SNAP_UNITS}. */
    public static float radiusFromHandle(float cx, float cy, float x, float y, boolean snap) {
        float r = (float) Math.hypot(x - cx, y - cy);
        if (snap) {
            r = Math.round(r / SNAP_UNITS) * SNAP_UNITS;
        }
        return Math.max(MIN_SIZE, r);
    }

    /** A spotlight {@code angle} pointing at the pointer, 0..360 without the followed rotation; snapped to 5°. */
    public static float angleFromHandle(float cx, float cy, float x, float y, float rotation, boolean snap) {
        float a = MathUtils.atan2(y - cy, x - cx) * MathUtils.radiansToDegrees - rotation;
        if (snap) {
            a = Math.round(a / SNAP_DEGREES) * SNAP_DEGREES;
        }
        a %= 360f;
        return a < 0f ? a + 360f : a;
    }

    /** A half angle between the light's direction and the pointer, 0..180; snapped to 5°. */
    public static float halfAngleFromHandle(float direction, float cx, float cy, float x, float y, boolean snap) {
        float a = MathUtils.atan2(y - cy, x - cx) * MathUtils.radiansToDegrees - direction;
        a = ((a % 360f) + 540f) % 360f - 180f;   // -180..180
        float half = Math.abs(a);
        if (snap) {
            half = Math.round(half / SNAP_DEGREES) * SNAP_DEGREES;
        }
        return Math.min(180f, half);
    }

    /** The box after dragging its top-right corner to (x, y): the bottom-left corner stays. */
    public static Rectangle boxFromCorner(OccluderGizmo o, float x, float y, boolean snap) {
        float[] local = rotate(x - o.x(), y - o.y(), -o.rotation());
        float w = local[0] - o.box().x;
        float h = local[1] - o.box().y;
        if (snap) {
            w = Math.round(w / SNAP_UNITS) * SNAP_UNITS;
            h = Math.round(h / SNAP_UNITS) * SNAP_UNITS;
        }
        return new Rectangle(o.box().x, o.box().y, Math.max(MIN_SIZE, w), Math.max(MIN_SIZE, h));
    }

    /**
     * The component fields a drag of {@code handle} to (x, y) sets: field name to JSON value. Empty when the entity
     * has no such light or occluder.
     */
    public static Map<String, JsonValue> drag(Gizmos gizmos, HandlePoint handle, float x, float y, boolean snap) {
        Map<String, JsonValue> fields = new LinkedHashMap<>();
        LightGizmo l = gizmos.light(handle.entityId());
        OccluderGizmo o = gizmos.occluder(handle.entityId());
        switch (handle.handle()) {
            case RADIUS -> {
                if (l != null) {
                    fields.put("radius", JsonNumbers.value(radiusFromHandle(l.x(), l.y(), x, y, snap)));
                    if (l.type() == LightType.SPOT) {
                        fields.put("angle",
                                JsonNumbers.value(angleFromHandle(l.x(), l.y(), x, y, l.rotation(), snap)));
                    }
                }
            }
            case OUTER -> {
                if (l != null) {
                    fields.put("outerAngle",
                            JsonNumbers.value(halfAngleFromHandle(l.direction(), l.x(), l.y(), x, y, snap)));
                }
            }
            case INNER -> {
                if (l != null) {
                    float inner = halfAngleFromHandle(l.direction(), l.x(), l.y(), x, y, snap);
                    fields.put("innerAngle", JsonNumbers.value(Math.min(inner, l.outerAngle())));
                }
            }
            case BOX_CORNER -> {
                if (o != null) {
                    Rectangle box = boxFromCorner(o, x, y, snap);
                    JsonValue value = new JsonValue(JsonValue.ValueType.object);
                    value.addChild("x", JsonNumbers.value(box.x));
                    value.addChild("y", JsonNumbers.value(box.y));
                    value.addChild("width", JsonNumbers.value(box.width));
                    value.addChild("height", JsonNumbers.value(box.height));
                    fields.put("box", value);
                }
            }
            case CIRCLE_RADIUS -> {
                if (o != null) {
                    fields.put("radius", JsonNumbers.value(radiusFromHandle(o.x(), o.y(), x, y, snap)));
                }
            }
        }
        return fields;
    }

    /** The component a handle edits. */
    public static String component(Handle handle) {
        return handle == Handle.BOX_CORNER || handle == Handle.CIRCLE_RADIUS ? "LightOccluder" : "Light";
    }

    // ---- document edits ----

    /**
     * The document with {@code fields} set in the entity's scene payload of {@code component}; the component is added
     * (as an override of its prefab's) when the scene payload has none. Other fields keep their order.
     */
    public static EcsSceneDocument withFields(EcsSceneDocument document, String entityId, String component,
            Map<String, JsonValue> fields) {
        EcsSceneDocument.EntityDocument entity = document.entity(entityId);
        if (entity == null) {
            throw new IllegalArgumentException("Entity does not exist: " + entityId);
        }
        String current = entity.components().get(component);
        EcsSceneDocument updated = current == null ? document.addComponent(entityId, component) : document;
        JsonValue payload = new JsonReader().parse(current == null ? "{}" : current);
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        for (JsonValue child = payload.child; child != null; child = child.next) {
            JsonValue value = fields.containsKey(child.name) ? fields.get(child.name) : child;
            out.addChild(child.name, LightingWorld.copy(value));
        }
        for (Map.Entry<String, JsonValue> field : fields.entrySet()) {
            if (!payload.has(field.getKey())) {
                out.addChild(field.getKey(), LightingWorld.copy(field.getValue()));
            }
        }
        return updated.updateComponent(entityId, component, out.toJson(JsonWriter.OutputType.json));
    }

    /** A new entity, added: the document and the entity's ID. */
    public record Added(EcsSceneDocument document, String entityId) {
    }

    /** Adds an entity named {@link #LIGHT_NAME} at (x, y) with a default {@code Light}. */
    public static Added addLight(EcsSceneDocument document, float x, float y) {
        return add(document, LIGHT_NAME, "Light", x, y);
    }

    /** Adds an entity named {@link #OCCLUDER_NAME} at (x, y) with a default {@code LightOccluder} (a 1x1 box). */
    public static Added addOccluder(EcsSceneDocument document, float x, float y) {
        return add(document, OCCLUDER_NAME, "LightOccluder", x, y);
    }

    private static Added add(EcsSceneDocument document, String name, String component, float x, float y) {
        EcsSceneDocument added = document.addEntity();
        String id = added.entities().get(added.entities().size() - 1).id();
        float sx = Math.round(x / SNAP_UNITS) * SNAP_UNITS;
        float sy = Math.round(y / SNAP_UNITS) * SNAP_UNITS;
        EcsSceneDocument updated = added.updateEntity(id, name, List.of()).updatePlacement(id, null, sx, sy)
                .addComponent(id, component);
        return new Added(updated, id);
    }

    // ---- helpers ----

    static float[] rotate(float x, float y, float degrees) {
        if (degrees == 0f) {
            return new float[] {x, y};
        }
        float c = MathUtils.cosDeg(degrees);
        float s = MathUtils.sinDeg(degrees);
        return new float[] {x * c - y * s, x * s + y * c};
    }

    private static float[] transformed(float[] local, float px, float py, float rotation) {
        float[] out = new float[local.length - local.length % 2];
        for (int i = 0; i + 1 < local.length; i += 2) {
            float[] p = rotate(local[i], local[i + 1], rotation);
            out[i] = px + p[0];
            out[i + 1] = py + p[1];
        }
        return out;
    }
}
