package dev.ember2d.kit.topdown.tactics;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Sense;
import dev.ember2d.kit.common.Team;
import dev.ember2d.kit.topdown.shooter.Thrown;

/**
 * Notices thrown projectiles about to explode near an agent (F-038): the most urgent one whose blast would reach the
 * agent (its radius plus {@link #margin}) writes {@code danger_point} (point: where it lands) and {@code danger_time}
 * (float: seconds until it explodes; {@link #NONE} when nothing threatens). Projectiles of the agent's own team are
 * ignored unless they hurt their own side. Use it for an urgent "dodge" option.
 */
@PublicApi
public final class DangerSense implements Sense {

    public static final String POINT = "danger_point";
    public static final String TIME = "danger_time";
    /** {@code danger_time} when no projectile threatens. */
    public static final float NONE = 99f;

    /** Extra distance beyond the blast radius that still counts, world units. */
    public float margin = 1f;
    private final Family thrown;

    public DangerSense(World world) {
        thrown = world.family(Thrown.class, Transform.class);
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        int time = board.key(TIME);
        int point = board.key(POINT);
        if (time == BlackboardLayout.NO_KEY && point == BlackboardLayout.NO_KEY) {
            return;
        }
        Vector2 at = world.get(agent, Transform.class).position;
        Team team = world.get(agent, Team.class);
        IntArray list = thrown.entities();
        float best = NONE;
        float bx = 0f;
        float by = 0f;
        for (int i = 0; i < list.size; i++) {
            Thrown t = world.get(list.get(i), Thrown.class);
            if (!t.def.friendlyFire && team != null && t.team != 0 && t.team == team.id) {
                continue;
            }
            float r = t.def.radius + margin;
            if (Vector2.dst2(at.x, at.y, t.toX, t.toY) > r * r) {
                continue;
            }
            float left = t.fuseLeft();
            if (left < best) {
                best = left;
                bx = t.toX;
                by = t.toY;
            }
        }
        if (time != BlackboardLayout.NO_KEY) {
            board.set(time, best);
        }
        if (point != BlackboardLayout.NO_KEY && best < NONE) {
            board.setPoint(point, bx, by);
        }
    }
}
