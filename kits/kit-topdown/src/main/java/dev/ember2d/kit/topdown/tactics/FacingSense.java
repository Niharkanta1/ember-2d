package dev.ember2d.kit.topdown.tactics;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.Sense;
import dev.ember2d.kit.topdown.TopDownBody;

/**
 * Looks where the body faces (F-038): copies a moving agent's {@link TopDownBody} facing into its {@link Sight}, so
 * agents walking along a path see ahead. Add it before the {@code SightSense}. Actions that turn the agent (aiming,
 * looking around) set both themselves.
 */
@PublicApi
public final class FacingSense implements Sense {

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        TopDownBody body = world.get(agent, TopDownBody.class);
        Sight sight = world.get(agent, Sight.class);
        if (body == null || sight == null || (body.moveX == 0f && body.moveY == 0f)) {
            return;
        }
        if (body.facingX != 0f || body.facingY != 0f) {
            sight.facing.set(body.facingX, body.facingY);
        }
    }
}
