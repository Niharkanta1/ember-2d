package dev.ember2d.kit.procgen.state;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GeneratedLevel;
import java.util.Objects;

/** The result of {@code LevelGenerator.restore} (F-073): the level and how it was rebuilt. */
@PublicApi
public final class LevelRestore {

    /** How a saved level was rebuilt. */
    public enum Outcome {
        /** Regenerated from the attempt seed with the same checksum; the changes are applied. */
        EXACT,
        /** The generator data changed; rebuilt from the saved snapshot, the changes applied. */
        SNAPSHOT,
        /**
         * The generator data changed and the save has no snapshot: a fresh level of the saved seed and parameters,
         * the changes <b>not</b> applied. The game decides what to tell the player.
         */
        DATA_CHANGED
    }

    private final GeneratedLevel level;
    private final Outcome outcome;
    private final String message;

    public LevelRestore(GeneratedLevel level, Outcome outcome, String message) {
        this.level = Objects.requireNonNull(level, "level");
        this.outcome = Objects.requireNonNull(outcome, "outcome");
        this.message = message == null ? "" : message;
    }

    /** The level, not yet finished; the caller finishes and disposes it. */
    public GeneratedLevel level() {
        return level;
    }

    public Outcome outcome() {
        return outcome;
    }

    /** One line for the log or the player. */
    public String message() {
        return message;
    }
}
