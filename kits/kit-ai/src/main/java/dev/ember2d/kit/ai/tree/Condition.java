package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/** A behaviour tree leaf (or a guard) that checks something (F-038); registered by name in the {@link ActionRegistry}. */
@PublicApi
public interface Condition {

    boolean test(AiContext c);

    /** Checks the node's parameters when the tree is loaded. */
    default void validate(Params params, java.util.List<String> problems) {
    }
}
