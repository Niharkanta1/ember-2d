package dev.ember2d.kit.ai.utility;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.tree.AiContext;

/**
 * A custom consideration input (F-038), registered by name on the {@link OptionLibrary}; inputs not registered are
 * read from the blackboard slot of that name.
 */
@PublicApi
public interface Input {

    float read(AiContext c);
}
