package dev.ember2d.kit.ai.schedule;

import dev.ember2d.core.PublicApi;

/**
 * A scheduled character's place in its day (F-038, component), kept by the {@link ScheduleSystem}; added to agents
 * whose {@code Brain.schedule} names a routine. {@link #character} links it to the {@link Residents}.
 */
@PublicApi
public final class Schedule {

    /** The character ID (from the routine file when not set). */
    public String character;

    /** Runtime: the routine followed and its running entry (indices), or -1. */
    public int routine = -1;
    public int entry = -1;
    /** Runtime: the activity under way, or null. */
    public String activity;
    /** Runtime: walking to the place, doing the activity, walking out of the map, or interrupted. */
    public Phase phase = Phase.IDLE;
    /** Runtime: the tree of a running interrupt, or null. */
    public String interrupt;
    /** Runtime: the walk is issued on the next fixed step, after the previous tree has been stopped. */
    boolean walkPending;

    /** Where a scheduled character is in its entry. */
    public enum Phase { IDLE, GOING, ACTIVITY, LEAVING, INTERRUPTED }
}
