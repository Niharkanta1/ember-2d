package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * Fills an agent's blackboard before it decides (F-038). Run by the {@link ThinkSystem} at the agent's think rate;
 * {@code delta} is the game time since the agent last thought. A sense writes only the slots the agent's layout has.
 */
@PublicApi
public interface Sense {

    void sense(World world, int agent, Blackboard board, float delta);
}
