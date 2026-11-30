package dev.ember2d.kit.ai.tree;

import dev.ember2d.core.PublicApi;

/** The result of ticking a behaviour tree node (F-038). */
@PublicApi
public enum Status {
    RUNNING, SUCCESS, FAILURE
}
