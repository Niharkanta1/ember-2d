package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;

/**
 * What a behaviour tree leaf sees (F-038): the agent, its blackboard, the node's parameters and the node's per-agent
 * state. One instance is reused for every leaf call; do not keep it.
 */
@PublicApi
public final class AiContext {

    World world;
    int agent;
    Blackboard board;
    EventBus events;
    Mover mover;
    RandomXS128 random;
    Params params;
    int[] ints;
    float[] floats;
    int intBase;
    int floatBase;
    float clock;

    /** A context for code outside trees that runs leaves, conditions or inputs (utility AI, schedules). */
    public AiContext() {
    }

    /**
     * Points the context at an agent (for code outside the {@link BehaviourSystem}); state slots are left empty.
     * Returns this.
     */
    public AiContext set(World world, int agent, Blackboard board, EventBus events, RandomXS128 random) {
        this.world = world;
        this.agent = agent;
        this.board = board;
        this.events = events;
        this.random = random;
        return this;
    }

    /** The parameters leaves and conditions read next. Returns this. */
    public AiContext withParams(Params params) {
        this.params = params;
        return this;
    }

    public World world() {
        return world;
    }

    public int agent() {
        return agent;
    }

    public Blackboard board() {
        return board;
    }

    public EventBus events() {
        return events;
    }

    /** The mover given to the {@link BehaviourSystem}, or null. */
    public Mover mover() {
        return mover;
    }

    /** The agent's random numbers, seeded from its entity handle (deterministic). */
    public RandomXS128 random() {
        return random;
    }

    /** Seconds of tree time since the agent started its current tree. */
    public float clock() {
        return clock;
    }

    public Params params() {
        return params;
    }

    /** A number parameter (booleans are 1 or 0), or 0. */
    public float param(String name) {
        return params.number(name, 0f);
    }

    public float param(String name, float defaultValue) {
        return params.number(name, defaultValue);
    }

    /** A string parameter, or null. */
    public String paramString(String name) {
        return params.string(name);
    }

    /** The blackboard key of the slot a string parameter names, or {@link BlackboardLayout#NO_KEY}. */
    public int paramKey(String name) {
        String slot = params.string(name);
        return slot == null ? BlackboardLayout.NO_KEY : board.key(slot);
    }

    public int intState(int slot) {
        return ints[intBase + slot];
    }

    public void setIntState(int slot, int value) {
        ints[intBase + slot] = value;
    }

    public float floatState(int slot) {
        return floats[floatBase + slot];
    }

    public void setFloatState(int slot, float value) {
        floats[floatBase + slot] = value;
    }
}
