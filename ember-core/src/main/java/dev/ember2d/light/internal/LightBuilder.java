package dev.ember2d.light.internal;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightType;

/**
 * Chooses which lights are drawn this frame and writes their vertices (F-031); no GL, so it is tested headless.
 * Lights are culled against the view, ordered by priority (high first) then distance to the view's centre (near
 * first), cut to the budget, and the first {@code maxShadowed} lights that cast shadows are marked shadowed. Shadowed
 * lights are written first (slots 0 .. {@link #shadowedCount} - 1), the others after them.
 *
 * <p>Vertex layout ({@link #VERTEX_FLOATS} floats): position (2), colour x intensity (4), light-space coordinates
 * -1..1 (2), cos inner, cos outer, falloff, spot flag (4), spot direction (2), radius and height (2).
 */
public final class LightBuilder {

    public static final int VERTEX_FLOATS = 16;
    public static final int LIGHT_FLOATS = VERTEX_FLOATS * 4;
    private static final float[] CORNERS = {-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f};

    /** Vertices of the drawn lights, in draw order. */
    public float[] vertices = new float[LIGHT_FLOATS * 16];
    /** Number of drawn lights. */
    public int drawn;
    /** Per drawn light: entity, world position, radius, whether it gets shadows. */
    public int[] entity = new int[16];
    public float[] x = new float[16];
    public float[] y = new float[16];
    public float[] radius = new float[16];
    public boolean[] shadowed = new boolean[16];
    public Light[] light = new Light[16];

    public int total;
    public int visible;
    public int culled;
    public int overBudget;
    public int shadowedCount;
    public int shadowsOverBudget;

    // candidates
    private final IntArray candidates = new IntArray();
    private int[] order = new int[16];
    private float[] cx = new float[16];
    private float[] cy = new float[16];
    private float[] dist2 = new float[16];
    private boolean[] flag = new boolean[16];
    private final Vector2 position = new Vector2();

    /**
     * @param alpha the render interpolation alpha (positions are interpolated like sprites)
     */
    public void build(World world, Family family, float alpha, Rectangle view, int maxLights, int maxShadowed) {
        total = 0;
        visible = 0;
        culled = 0;
        overBudget = 0;
        shadowedCount = 0;
        shadowsOverBudget = 0;
        drawn = 0;
        candidates.clear();
        float centreX = view.x + view.width / 2f;
        float centreY = view.y + view.height / 2f;
        IntArray entities = family.entities();
        ensureCandidates(entities.size);
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            Light l = world.get(e, Light.class);
            if (!l.enabled || l.intensity <= 0f || l.radius <= 0f) {
                continue;
            }
            total++;
            Transform t = world.get(e, Transform.class);
            t.interpolated(alpha, position);
            float rotation = t.interpolatedRotation(alpha);
            float ox = l.offset.x;
            float oy = l.offset.y;
            if (rotation != 0f && (ox != 0f || oy != 0f)) {
                float c = MathUtils.cosDeg(rotation);
                float s = MathUtils.sinDeg(rotation);
                float rx = ox * c - oy * s;
                oy = ox * s + oy * c;
                ox = rx;
            }
            float px = position.x + ox;
            float py = position.y + oy;
            float r = l.radius;
            if (px + r < view.x || px - r > view.x + view.width || py + r < view.y || py - r > view.y + view.height) {
                culled++;
                continue;
            }
            int k = candidates.size;
            candidates.add(e);
            cx[k] = px;
            cy[k] = py;
            float dx = px - centreX;
            float dy = py - centreY;
            dist2[k] = dx * dx + dy * dy;
            order[k] = k;
        }
        visible = candidates.size;
        int n = visible;
        if (n > maxLights) {
            sort(world, n);
            overBudget = n - maxLights;
            n = maxLights;
        } else if (maxShadowed < n) {
            sort(world, n);   // shadows go to the most important lights
        }
        ensureDrawn(n);
        // which lights get shadows: the first maxShadowed that cast them, in priority order
        for (int i = 0; i < n; i++) {
            Light l = world.get(candidates.get(order[i]), Light.class);
            boolean gets = l.castShadows && shadowedCount < maxShadowed;
            flag[i] = gets;
            if (gets) {
                shadowedCount++;
            } else if (l.castShadows) {
                shadowsOverBudget++;
            }
        }
        // shadowed lights first (drawn one by one), then the rest (drawn together in one call)
        int nextShadowed = 0;
        int nextPlain = shadowedCount;
        for (int i = 0; i < n; i++) {
            int k = order[i];
            int e = candidates.get(k);
            Light l = world.get(e, Light.class);
            int slot = flag[i] ? nextShadowed++ : nextPlain++;
            entity[slot] = e;
            x[slot] = cx[k];
            y[slot] = cy[k];
            radius[slot] = l.radius;
            shadowed[slot] = flag[i];
            light[slot] = l;
            float rotation = l.followRotation ? world.get(e, Transform.class).interpolatedRotation(alpha) : 0f;
            write(slot, l, cx[k], cy[k], rotation);
        }
        drawn = n;
    }

    /** Writes one light's four vertices at slot {@code i}. */
    void write(int i, Light l, float px, float py, float rotation) {
        int o = i * LIGHT_FLOATS;
        float r = l.radius;
        boolean spot = l.type == LightType.SPOT;
        float angle = l.angle + rotation;
        float dirX = MathUtils.cosDeg(angle);
        float dirY = MathUtils.sinDeg(angle);
        float outer = Math.max(0.01f, l.outerAngle);
        float inner = Math.min(l.innerAngle, outer - 0.01f);
        float cosInner = MathUtils.cosDeg(inner);
        float cosOuter = MathUtils.cosDeg(outer);
        float red = l.color.r * l.intensity;
        float green = l.color.g * l.intensity;
        float blue = l.color.b * l.intensity;
        for (int c = 0; c < 4; c++) {
            float lx = CORNERS[c * 2];
            float ly = CORNERS[c * 2 + 1];
            vertices[o] = px + lx * r;
            vertices[o + 1] = py + ly * r;
            vertices[o + 2] = red;
            vertices[o + 3] = green;
            vertices[o + 4] = blue;
            vertices[o + 5] = 1f;
            vertices[o + 6] = lx;
            vertices[o + 7] = ly;
            vertices[o + 8] = cosInner;
            vertices[o + 9] = cosOuter;
            vertices[o + 10] = Math.max(0.01f, l.falloff);
            vertices[o + 11] = spot ? 1f : 0f;
            vertices[o + 12] = dirX;
            vertices[o + 13] = dirY;
            vertices[o + 14] = r;
            vertices[o + 15] = l.height;
            o += VERTEX_FLOATS;
        }
    }

    /** Priority high first, then nearest the view's centre; a shell sort over {@code order}, no allocation. */
    private void sort(World world, int n) {
        for (int gap = n / 2; gap > 0; gap /= 2) {
            for (int i = gap; i < n; i++) {
                int k = order[i];
                int pk = world.get(candidates.get(k), Light.class).priority;
                int j = i;
                while (j >= gap && before(world, k, pk, order[j - gap])) {
                    order[j] = order[j - gap];
                    j -= gap;
                }
                order[j] = k;
            }
        }
    }

    private boolean before(World world, int a, int priorityA, int b) {
        int pb = world.get(candidates.get(b), Light.class).priority;
        if (priorityA != pb) {
            return priorityA > pb;
        }
        return dist2[a] < dist2[b];
    }

    private void ensureCandidates(int n) {
        if (order.length < n) {
            int size = Math.max(n, order.length * 2);
            order = new int[size];
            cx = new float[size];
            cy = new float[size];
            dist2 = new float[size];
            flag = new boolean[size];
        }
    }

    private void ensureDrawn(int n) {
        if (entity.length < n) {
            int size = Math.max(n, entity.length * 2);
            entity = new int[size];
            x = new float[size];
            y = new float[size];
            radius = new float[size];
            shadowed = new boolean[size];
            light = new Light[size];
        }
        if (vertices.length < n * LIGHT_FLOATS) {
            vertices = new float[Math.max(n, vertices.length / LIGHT_FLOATS * 2) * LIGHT_FLOATS];
        }
    }
}
