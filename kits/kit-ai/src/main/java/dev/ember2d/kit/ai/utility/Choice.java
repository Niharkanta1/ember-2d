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
    int forced = -1;
    private final String[] log = new String[LOG_SIZE];
    private int logCount;
    /** Decisions kept in the log. */
    public static final int LOG_SIZE = 16;

    public OptionScores scores() {
        return scores;
    }

    /** The running option's name, or null. */
    public String current() {
        return set == null || current < 0 ? null : set.name(current);
    }

    /** The last decisions, oldest first ("12.30 s: fight -> flee (0.82)"). */
    public java.util.List<String> log() {
        java.util.List<String> out = new java.util.ArrayList<>();
        int n = Math.min(logCount, LOG_SIZE);
        for (int i = logCount - n; i < logCount; i++) {
            out.add(log[i % LOG_SIZE]);
        }
        return out;
    }

    void record(String line) {
        log[logCount % LOG_SIZE] = line;
        logCount++;
    }

    /** The option forced from the debugger, or null. */
    public String forced() {
        return set == null || forced < 0 ? null : set.name(forced);
    }

    /** Why no option runs ("no option above 0"), or null. */
    public String idleReason() {
        return idleReason;
    }
}
