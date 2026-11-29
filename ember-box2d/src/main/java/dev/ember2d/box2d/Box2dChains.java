package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.PublicApi;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Ropes, chains and rope bridges made of segment prefabs joined by {@link RevoluteJoint}s (F-033). The segment
 * prefab needs a {@code RigidBody} (a box; its width is set to each segment's length) and may be {@link Grabbable}.
 *
 * <p>Each segment owns the joint to the one before it (the first to {@code from}, or the world). The far end, when
 * there is one, gets a {@code RevoluteJoint} to the last segment, so it must not have one of its own. Segments of one
 * rope do not collide with each other.
 */
@PublicApi
public final class Box2dChains {

    private static int nextGroup = -1000;

    private Box2dChains() {
    }

    /** A taut rope between the positions of {@code from} and {@code to}. */
    public static int[] rope(World world, PrefabLibrary prefabs, int from, int to, int segments,
            String segmentPrefab) {
        Transform a = world.get(from, Transform.class);
        Transform b = world.get(to, Transform.class);
        Objects.requireNonNull(a, "from has no Transform");
        Objects.requireNonNull(b, "to has no Transform");
        return rope(world, prefabs, from, a.position.x, a.position.y, to, b.position.x, b.position.y, segments,
                segmentPrefab, 1f);
    }

    /**
     * A rope from the world point ({@code fromX}, {@code fromY}) on {@code from} (or {@link World#NONE}: pinned to the
     * world) to ({@code toX}, {@code toY}) on {@code to} (or {@link World#NONE}: a free end). {@code slack} above 1
     * makes the rope longer than the gap, so it sags (1.05 = 5 % longer).
     *
     * @return the segment entities, from the start
     */
    public static int[] rope(World world, PrefabLibrary prefabs, int from, float fromX, float fromY, int to,
            float toX, float toY, int segments, String segmentPrefab, float slack) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(prefabs, "prefabs");
        Objects.requireNonNull(segmentPrefab, "segmentPrefab");
        if (segments < 1) {
            throw new IllegalArgumentException("A rope needs at least one segment, got " + segments);
        }
        float gap = (float) Math.hypot(toX - fromX, toY - fromY);
        // The rope hangs as a parabola whose length is slack x gap: L(1 + 8/3 (h/L)^2) = slack L.
        float sag = slack > 1f ? gap * (float) Math.sqrt(3f * (slack - 1f) / 8f) : 0f;
        int group = nextGroup();
        float[] px = new float[segments + 1];
        float[] py = new float[segments + 1];
        for (int k = 0; k <= segments; k++) {
            float t = (float) k / segments;
            px[k] = fromX + (toX - fromX) * t;
            py[k] = fromY + (toY - fromY) * t - 4f * sag * t * (1f - t);
        }
        int[] out = new int[segments];
        Map<String, Object> overrides = new HashMap<>();
        for (int k = 0; k < segments; k++) {
            float dx = px[k + 1] - px[k];
            float dy = py[k + 1] - py[k];
            float length = (float) Math.hypot(dx, dy);
            overrides.clear();
            overrides.put("RigidBody.width", length);
            overrides.put("RigidBody.group", group);
            overrides.put("Transform.rotation", MathUtils.atan2(dy, dx) * MathUtils.radiansToDegrees);
            int segment = prefabs.spawn(world, segmentPrefab, (px[k] + px[k + 1]) / 2f, (py[k] + py[k + 1]) / 2f,
                    overrides);
            RevoluteJoint joint = world.add(segment, new RevoluteJoint());
            joint.anchor.set(-length / 2f, 0f);
            int previous = k == 0 ? from : out[k - 1];
            joint.other = previous == World.NONE ? null : world.ref(previous);
            out[k] = segment;
        }
        if (to != World.NONE) {
            Transform end = world.get(to, Transform.class);
            RevoluteJoint joint = world.add(to, new RevoluteJoint());
            float angle = -end.rotation * MathUtils.degreesToRadians;
            float lx = toX - end.position.x;
            float ly = toY - end.position.y;
            joint.anchor.set(lx * MathUtils.cos(angle) - ly * MathUtils.sin(angle),
                    lx * MathUtils.sin(angle) + ly * MathUtils.cos(angle));
            joint.other = world.ref(out[segments - 1]);
        }
        return out;
    }

    private static synchronized int nextGroup() {
        int g = nextGroup--;
        if (nextGroup < -30000) {
            nextGroup = -1000;
        }
        return g;
    }
}
