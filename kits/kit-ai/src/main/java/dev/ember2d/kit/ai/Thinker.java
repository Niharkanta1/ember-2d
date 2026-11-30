package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * Decides after the senses have run (F-038): utility AI and schedules plug in here, and so can a game's own logic.
 * Called by the {@link ThinkSystem} at the agent's think rate.
 */
@PublicApi
public interface Thinker {

    void think(World world, int agent, Brain brain, Blackboard board, float delta);
}
