package dev.ember2d.kit.ai.utility;

import dev.ember2d.core.PublicApi;

/** An agent's option scores from its last decision (F-038), for the debugger and tests. */
@PublicApi
public final class OptionScores {

    String[] names = new String[0];
    float[] scores = new float[0];
    String chosen;

    public int count() {
        return names.length;
    }

    public String name(int i) {
        return names[i];
    }

    public float score(int i) {
        return scores[i];
    }

    /** The chosen option, or null when the agent idles. */
    public String chosen() {
        return chosen;
    }

    /** The score of an option by name, or -1. */
    public float score(String name) {
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(name)) {
                return scores[i];
            }
        }
        return -1f;
    }

    /** Appends the best three, "TakeCover 0.82 / Shoot 0.61 / Heal 0.12", without allocating per call beyond out. */
    public void describe(StringBuilder out, int max) {
        int shown = 0;
        float last = Float.MAX_VALUE;
        int lastIndex = -1;
        while (shown < max) {
            int best = -1;
            for (int i = 0; i < scores.length; i++) {
                boolean after = scores[i] < last || (scores[i] == last && i > lastIndex);
                if (after && (best < 0 || scores[i] > scores[best])) {
                    best = i;
                }
            }
            if (best < 0) {
                return;
            }
            if (shown > 0) {
                out.append(" / ");
            }
            out.append(names[best]).append(' ');
            int h = Math.round(scores[best] * 100f);
            out.append(h / 100).append('.').append(h % 100 < 10 ? "0" : "").append(h % 100);
            last = scores[best];
            lastIndex = best;
            shown++;
        }
    }
}
