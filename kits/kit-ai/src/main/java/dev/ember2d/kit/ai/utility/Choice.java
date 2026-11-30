package dev.ember2d.kit.ai.utility;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.core.PublicApi;

/**
 * An agent's utility state (F-038, component; the {@link UtilitySystem} adds it): the running option, the last scores
 * and the cooldowns. Read it through {@link #scores()} (debugger, tests).
 */
@PublicApi
public final class Choice {

    OptionSet set;
    final OptionScores scores = new OptionScores();
    float[] readyAt = new float[0];
    int current = -1;
    float currentRaw;
    String heldToken;
    float clock;
    float sinceSwitch;
    RandomXS128 random;
    String idleReason;

    public OptionScores scores() {
        return scores;
    }

    /** The running option's name, or null. */
    public String current() {
        return set == null || current < 0 ? null : set.name(current);
    }

    /** Why no option runs ("no option above 0"), or null. */
    public String idleReason() {
        return idleReason;
    }
}
