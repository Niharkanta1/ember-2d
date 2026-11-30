package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;

/** Thrown by {@link GenContext#fail}: this attempt is rejected; the generator tries again with a derived seed. */
@PublicApi
public final class GenerationFailed extends RuntimeException {

    public GenerationFailed(String reason) {
        super(reason);
    }
}
