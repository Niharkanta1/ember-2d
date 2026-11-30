package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/** Queued by the {@code say} action (F-038): show {@code text} over the agent for {@code seconds} (a speech bubble). */
@PublicApi
public record Say(int agent, String text, float seconds) {
}
