package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/**
 * A behaviour tree leaf that does something over time (F-038). One instance per tree node, shared by every agent
 * running the tree: keep per-agent state in the context ({@link AiContext#intState}, {@link AiContext#floatState}),
 * declaring how many slots with {@link #intSlots()} and {@link #floatSlots()}. Register it by name in the
 * {@link ActionRegistry}.
 */
@PublicApi
public interface Action {

    /** Called when the node starts running for an agent. */
    default void start(AiContext c) {
    }

    /** Called every tick while running; {@code delta} is the fixed step. */
    Status update(AiContext c, float delta);

    /** Called when a running node is stopped from above (a guard failed, the tree was switched). */
    default void abort(AiContext c) {
    }

    /** Per-agent int state slots this action needs. */
    default int intSlots() {
        return 0;
    }

    /** Per-agent float state slots this action needs. */
    default int floatSlots() {
        return 0;
    }

    /**
     * Checks the node's parameters when the tree is loaded; add each problem (without a path) to {@code problems}.
     */
    default void validate(Params params, java.util.List<String> problems) {
    }
}
