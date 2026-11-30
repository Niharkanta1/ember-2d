package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/**
 * Moves agents for the {@code move_to} action (F-038): kits implement it on their movement (kit-topdown steering and
 * paths, platformer walking). Give it to the {@link BehaviourSystem}.
 */
@PublicApi
public interface Mover {

    /** Starts or retargets a move; {@code speedScale} 1 is the agent's normal speed. */
    void moveTo(int agent, float x, float y, float speedScale);

    /** True once the agent reached the last target (or cannot get closer). */
    boolean arrived(int agent);

    void stop(int agent);
}
