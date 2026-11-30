package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/** Queued by the {@code emit} action (F-038): a named signal from an agent's tree for game code ("shoot", "alert"). */
@PublicApi
public record AiSignal(int agent, String name) {
}
