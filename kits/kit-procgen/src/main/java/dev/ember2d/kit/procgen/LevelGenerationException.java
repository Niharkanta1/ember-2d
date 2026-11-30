package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import java.util.List;

/**
 * A pipeline failed every attempt (F-040): the message gives the pipeline, the seeds tried and the last reason. Games
 * can fall back to a hand-made level.
 */
@PublicApi
public final class LevelGenerationException extends RuntimeException {

    private final List<Long> seeds;
    private final String reason;

    public LevelGenerationException(String pipeline, List<Long> seeds, String reason) {
        super("Pipeline " + pipeline + " made no playable level in " + seeds.size() + " attempt(s); last reason: "
                + reason + "; seeds tried: " + seeds);
        this.seeds = List.copyOf(seeds);
        this.reason = reason;
    }

    public List<Long> seeds() {
        return seeds;
    }

    public String reason() {
        return reason;
    }
}
