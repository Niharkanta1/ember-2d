package dev.ember2d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.Team;
import java.util.Objects;

/**
 * Sight (F-038): for agents with {@link Sight}, the nearest living entity of another {@link Team} (with
 * {@link Health} and a {@link Transform}) inside the agent's view cone and range with a clear {@link LineOfSight}.
 * Writes, where the layout has them:
 * <ul>
 *   <li>{@code see_target} (entity): who it sees, or saw within the memory; {@link World#NONE} once forgotten;</li>
 *   <li>{@code see_visible} (bool): seen right now;</li>
 *   <li>{@code see_point} (point): where it was last seen;</li>
 *   <li>{@code see_age} (float): seconds since it was last seen (0 while visible);</li>
 *   <li>{@code see_distance} (float): distance to the last seen point when it was seen.</li>
 * </ul>
 * An agent without a {@link Team} sees every team's members. Allocation-free.
 */
@PublicApi
public final class SightSense implements Sense {

    public static final String TARGET = "see_target";
    public static final String VISIBLE = "see_visible";
    public static final String POINT = "see_point";
    public static final String AGE = "see_age";
    public static final String DISTANCE = "see_distance";

    private final LineOfSight lineOfSight;
    private Family candidates;
    private World familyWorld;

    public SightSense(LineOfSight lineOfSight) {
        this.lineOfSight = Objects.requireNonNull(lineOfSight, "lineOfSight");
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        if (!world.has(agent, Sight.class) || !world.has(agent, Transform.class)) {
            return;
        }
        if (familyWorld != world) {
            familyWorld = world;
            candidates = world.family(Team.class, Transform.class, Health.class);
        }
        Sight sight = world.get(agent, Sight.class);
        Transform self = world.get(agent, Transform.class);
        float ax = self.position.x;
        float ay = self.position.y;
        boolean hasTeam = world.has(agent, Team.class);
        int team = hasTeam ? world.get(agent, Team.class).id : 0;
        float facingLen = sight.facing.len();
        float fx = facingLen > 0f ? sight.facing.x / facingLen : 1f;
        float fy = facingLen > 0f ? sight.facing.y / facingLen : 0f;
        float cosHalf = MathUtils.cosDeg(Math.min(360f, sight.fovDegrees) / 2f);
        float range2 = sight.range * sight.range;

        int best = World.NONE;
        float bestD2 = Float.MAX_VALUE;
        float bx = 0f;
        float by = 0f;
        IntArray list = candidates.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            if (e == agent || (hasTeam && world.get(e, Team.class).id == team) || world.get(e, Health.class).dead) {
                continue;
            }
            Transform t = world.get(e, Transform.class);
            float dx = t.position.x - ax;
            float dy = t.position.y - ay;
            float d2 = dx * dx + dy * dy;
            if (d2 > range2 || d2 >= bestD2) {
                continue;
            }
            float d = (float) Math.sqrt(d2);
            if (d > 1e-4f && sight.fovDegrees < 360f && (dx * fx + dy * fy) / d < cosHalf) {
                continue;
            }
            if (!lineOfSight.clear(ax, ay, t.position.x, t.position.y)) {
                continue;
            }
            best = e;
            bestD2 = d2;
            bx = t.position.x;
            by = t.position.y;
        }

        int target = board.key(TARGET);
        int visible = board.key(VISIBLE);
        int point = board.key(POINT);
        int age = board.key(AGE);
        int distance = board.key(DISTANCE);
        if (best != World.NONE) {
            if (target != BlackboardLayout.NO_KEY) {
                board.setEntity(target, best);
            }
            if (visible != BlackboardLayout.NO_KEY) {
                board.set(visible, true);
            }
            if (point != BlackboardLayout.NO_KEY) {
                board.setPoint(point, bx, by);
            }
            if (age != BlackboardLayout.NO_KEY) {
                board.set(age, 0f);
            }
            if (distance != BlackboardLayout.NO_KEY) {
                board.set(distance, (float) Math.sqrt(bestD2));
            }
            return;
        }
        if (visible != BlackboardLayout.NO_KEY) {
            board.set(visible, false);
        }
        float seconds = Float.MAX_VALUE;
        if (age != BlackboardLayout.NO_KEY) {
            seconds = Math.min(board.getFloat(age) + delta, 1e9f);
            board.set(age, seconds);
        }
        if (target != BlackboardLayout.NO_KEY && board.getEntity(target) != World.NONE
                && (seconds > sight.memorySeconds || !world.isAlive(board.getEntity(target)))) {
            board.setEntity(target, World.NONE);
        }
    }
}
