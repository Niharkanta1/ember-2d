package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember2d.ecs.World;

/**
 * Buoyancy zones (F-033), for {@link Box2dSystem}: tracks the fixtures inside each water sensor and pushes their
 * bodies by the submerged area, clipped polygon by polygon against the water's box.
 */
final class Water {

    private static final int CIRCLE_SEGMENTS = 12;

    /** Water entity: the fixtures inside it, and how many fixtures of each body. */
    private final IntMap<Array<Fixture>> fixtures = new IntMap<>();
    private final IntMap<ObjectIntMap<Body>> counts = new IntMap<>();
    private final Vector2 v = new Vector2();
    private float[] poly = new float[32];
    private float[] clip = new float[32];
    private float[] scratch = new float[32];
    private int clipCount;
    private float centroidX;
    private float centroidY;

    /** A fixture entered the water; true if it is the first of its body. */
    boolean enter(int water, Fixture fixture) {
        Array<Fixture> list = fixtures.get(water);
        if (list == null) {
            list = new Array<>(false, 8);
            fixtures.put(water, list);
            counts.put(water, new ObjectIntMap<>());
        }
        list.add(fixture);
        ObjectIntMap<Body> c = counts.get(water);
        Body body = fixture.getBody();
        int n = c.getAndIncrement(body, 0, 1);
        return n == 0;
    }

    /** A fixture left the water; true if it was the last of its body. */
    boolean leave(int water, Fixture fixture) {
        Array<Fixture> list = fixtures.get(water);
        if (list == null || !list.removeValue(fixture, true)) {
            return false;
        }
        ObjectIntMap<Body> c = counts.get(water);
        Body body = fixture.getBody();
        int n = c.get(body, 0) - 1;
        if (n <= 0) {
            c.remove(body, 0);
            return true;
        }
        c.put(body, n);
        return false;
    }

    boolean isWater(int entity) {
        return fixtures.containsKey(entity);
    }

    /** Removes a water zone (its entity or component is gone). */
    void forgetWater(int water) {
        fixtures.remove(water);
        counts.remove(water);
    }

    void clear() {
        fixtures.clear();
        counts.clear();
    }

    /** Applies buoyancy, drag and flow to every body in water, before the step. */
    void apply(World world, IntMap<Body> bodies, Vector2 gravity) {
        for (IntMap.Entry<Array<Fixture>> e : fixtures) {
            int waterEntity = e.key;
            Buoyancy water = world.isAlive(waterEntity) ? world.get(waterEntity, Buoyancy.class) : null;
            Body waterBody = bodies.get(waterEntity);
            RigidBody rb = water == null ? null : world.get(waterEntity, RigidBody.class);
            if (water == null || waterBody == null || rb == null) {
                continue;
            }
            Vector2 wp = waterBody.getPosition();
            float x0 = wp.x + rb.offset.x - rb.width / 2f;
            float y0 = wp.y + rb.offset.y - rb.height / 2f;
            float x1 = x0 + rb.width;
            float y1 = y0 + rb.height;
            Array<Fixture> list = e.value;
            for (int i = 0; i < list.size; i++) {
                push(list.get(i), water, x0, y0, x1, y1, gravity);
            }
        }
    }

    private void push(Fixture fixture, Buoyancy water, float x0, float y0, float x1, float y1, Vector2 gravity) {
        Body body = fixture.getBody();
        if (body.getType() != BodyDef.BodyType.DynamicBody || body.getGravityScale() == 0f) {
            return;
        }
        int n = worldPolygon(fixture);
        if (n < 3) {
            return;
        }
        float fullArea = Math.abs(area(poly, n));
        clipBox(n, x0, y0, x1, y1);
        if (clipCount < 3) {
            return;
        }
        float area = Math.abs(areaAndCentroid(clip, clipCount));
        if (area <= 1e-6f) {
            return;
        }
        float scale = body.getGravityScale();
        float lift = water.density * area * scale;
        body.applyForce(-gravity.x * lift, -gravity.y * lift, centroidX, centroidY, true);
        v.set(body.getLinearVelocityFromWorldPoint(v.set(centroidX, centroidY)));
        float drag = water.linearDrag * water.density * area;
        body.applyForce(-(v.x - water.flowX) * drag, -(v.y - water.flowY) * drag, centroidX, centroidY, true);
        float fraction = fullArea > 0f ? Math.min(1f, area / fullArea) : 0f;
        body.applyTorque(-water.angularDrag * body.getInertia() * body.getAngularVelocity() * fraction, true);
    }

    /** The fixture's outline in world coordinates into {@link #poly}; returns the vertex count. */
    private int worldPolygon(Fixture fixture) {
        Shape shape = fixture.getShape();
        Body body = fixture.getBody();
        if (shape instanceof PolygonShape p) {
            int n = p.getVertexCount();
            ensure(n);
            for (int i = 0; i < n; i++) {
                p.getVertex(i, v);
                Vector2 w = body.getWorldPoint(v);
                poly[i * 2] = w.x;
                poly[i * 2 + 1] = w.y;
            }
            return n;
        } else if (shape instanceof CircleShape c) {
            Vector2 centre = body.getWorldPoint(c.getPosition());
            float cx = centre.x;
            float cy = centre.y;
            float r = c.getRadius();
            ensure(CIRCLE_SEGMENTS);
            for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
                float angle = i * MathUtils.PI2 / CIRCLE_SEGMENTS;
                poly[i * 2] = cx + r * MathUtils.cos(angle);
                poly[i * 2 + 1] = cy + r * MathUtils.sin(angle);
            }
            return CIRCLE_SEGMENTS;
        }
        return 0;
    }

    private void ensure(int n) {
        if (poly.length < n * 4) {
            poly = new float[n * 4];
        }
        if (clip.length < n * 4 + 16) {
            clip = new float[n * 4 + 16];
            scratch = new float[n * 4 + 16];
        }
    }

    /** Sutherland-Hodgman clipping of {@link #poly} by the box, into {@link #clip}. */
    private void clipBox(int n, float x0, float y0, float x1, float y1) {
        System.arraycopy(poly, 0, clip, 0, n * 2);
        clipCount = n;
        clipCount = clipEdge(clipCount, 0, x0, true);
        clipCount = clipEdge(clipCount, 0, x1, false);
        clipCount = clipEdge(clipCount, 1, y0, true);
        clipCount = clipEdge(clipCount, 1, y1, false);
    }

    /** Keeps the part of {@link #clip} where coordinate {@code axis} is above ({@code keepAbove}) or below the line. */
    private int clipEdge(int n, int axis, float line, boolean keepAbove) {
        if (n == 0) {
            return 0;
        }
        int out = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = clip[i * 2];
            float ay = clip[i * 2 + 1];
            float bx = clip[j * 2];
            float by = clip[j * 2 + 1];
            float ac = axis == 0 ? ax : ay;
            float bc = axis == 0 ? bx : by;
            boolean aIn = keepAbove ? ac >= line : ac <= line;
            boolean bIn = keepAbove ? bc >= line : bc <= line;
            if (aIn) {
                scratch[out * 2] = ax;
                scratch[out * 2 + 1] = ay;
                out++;
            }
            if (aIn != bIn) {
                float t = (line - ac) / (bc - ac);
                scratch[out * 2] = ax + (bx - ax) * t;
                scratch[out * 2 + 1] = ay + (by - ay) * t;
                out++;
            }
        }
        float[] swap = clip;
        clip = scratch;
        scratch = swap;
        return out;
    }

    private static float area(float[] p, int n) {
        float sum = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            sum += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1];
        }
        return sum / 2f;
    }

    /** Signed area; the centroid goes into {@link #centroidX}/{@link #centroidY}. */
    private float areaAndCentroid(float[] p, int n) {
        float sum = 0f;
        float cx = 0f;
        float cy = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float cross = p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1];
            sum += cross;
            cx += (p[i * 2] + p[j * 2]) * cross;
            cy += (p[i * 2 + 1] + p[j * 2 + 1]) * cross;
        }
        float a = sum / 2f;
        if (Math.abs(a) > 1e-9f) {
            centroidX = cx / (6f * a);
            centroidY = cy / (6f * a);
        }
        return a;
    }
}
