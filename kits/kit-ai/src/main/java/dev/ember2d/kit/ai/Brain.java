package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;

/**
 * An agent's decision maker (F-038, component): which decision source it uses and how often it thinks. The
 * {@link ThinkSystem} runs its senses and {@link Thinker}s every {@code 1 / thinkHz} seconds, staggered across agents.
 * The blackboard layout is on the agent's {@link Blackboard}.
 */
@PublicApi
public final class Brain {

    /** Utility option set asset ID, or null (I-1020). */
    public String options;
    /** Routine asset ID, or null (I-1060). */
    public String schedule;
    /** Thinks per second of game time. */
    public float thinkHz = 8f;
    /** Stops thinking and the agent's behaviour tree (debugging: the dev tools' AI panel). */
    public boolean paused;

    // runtime (ThinkSystem)
    boolean started;
    float timer;
    float sinceThink;
}
