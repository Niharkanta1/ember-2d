package dev.ember2d.kit.ai.schedule;

import dev.ember2d.core.PublicApi;

/** Where a scheduled character is right now (F-038), filled by {@link Residents#where}. */
@PublicApi
public final class Where {

    /** The map, or null when the routine names no known place. */
    public String map;
    public float x;
    public float y;
    /** The routine followed today and its running entry (indices), or -1. */
    public int routine = -1;
    public int entry = -1;
    /** The activity of the running entry. */
    public String activity;
    /** Whether the character is still on its way to the entry's place. */
    public boolean moving;

    @Override
    public String toString() {
        return map + " (" + Math.round(x * 10f) / 10f + ", " + Math.round(y * 10f) / 10f + ") " + activity
                + (moving ? " (on the way)" : "");
    }
}
