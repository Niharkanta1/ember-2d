package dev.ember2d.kit.topdown.tactics;

import com.badlogic.gdx.utils.IntFloatMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.tree.Mover;
import dev.ember2d.kit.topdown.TopDownBody;
import dev.ember2d.kit.topdown.ai.Steering;
import java.util.Objects;

/**
 * Moves top-down agents for {@code move_to} (F-038) through their {@link Steering} (paths on the tile grid with the
 * {@code AiSystem}): the agent needs a {@code Steering} and a {@link TopDownBody}. The speed scale changes the body's
 * {@code maxSpeed} while moving (its own speed is restored on stop). Arrived means within the steering's
 * {@code arriveRadius} plus a small margin, or no path to the target.
 */
@PublicApi
public final class TopDownMover implements Mover {

    /** Extra arrival distance, world units. */
    public static final float MARGIN = 0.15f;
    /** A new target this far from the last one plans a new path at once (closer ones wait for the repath timer). */
    public static final float REPLAN_DISTANCE = 0.5f;

    private final World world;
    private final IntFloatMap baseSpeed = new IntFloatMap();

    public TopDownMover(World world) {
        this.world = Objects.requireNonNull(world, "world");
    }

    @Override
    public void moveTo(int agent, float x, float y, float speedScale) {
        Steering s = world.get(agent, Steering.class);
        TopDownBody body = world.get(agent, TopDownBody.class);
        if (s == null || body == null) {
            return;
        }
        float dx = x - s.targetX;
        float dy = y - s.targetY;
        boolean retarget = s.mode == Steering.Mode.FOLLOW_PATH && s.target == null
                && dx * dx + dy * dy <= REPLAN_DISTANCE * REPLAN_DISTANCE;
        s.mode = Steering.Mode.FOLLOW_PATH;
        s.target = null;
        s.targetX = x;
        s.targetY = y;
        if (!retarget) {
            s.repathLeft = 0f;
            s.pathFound = true;
        }
        float base = baseSpeed.get(agent, Float.NaN);
        if (Float.isNaN(base)) {
            base = body.maxSpeed;
            baseSpeed.put(agent, base);
        }
        body.maxSpeed = base * speedScale;
        body.useInput = false;
    }

    @Override
    public boolean arrived(int agent) {
        Steering s = world.get(agent, Steering.class);
        Transform t = world.get(agent, Transform.class);
        if (s == null || t == null) {
            return true;
        }
        if (!s.pathFound && s.repathLeft > 0f) {
            return true;   // planned and found no way: cannot get closer
        }
        float dx = s.targetX - t.position.x;
        float dy = s.targetY - t.position.y;
        float r = s.arriveRadius + MARGIN;
        return dx * dx + dy * dy <= r * r;
    }

    @Override
    public void stop(int agent) {
        Steering s = world.get(agent, Steering.class);
        TopDownBody body = world.get(agent, TopDownBody.class);
        if (s != null) {
            s.mode = Steering.Mode.NONE;
        }
        if (body != null) {
            body.moveX = 0f;
            body.moveY = 0f;
            float base = baseSpeed.get(agent, Float.NaN);
            if (!Float.isNaN(base)) {
                body.maxSpeed = base;
                baseSpeed.remove(agent, 0f);
            }
        }
    }
}
