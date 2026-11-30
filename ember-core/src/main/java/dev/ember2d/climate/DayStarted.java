package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/**
 * Queued when the clock is on a new day (F-039): at midnight, or once after a jump.
 *
 * <p>{@link #daysPassed} is how many days were lived to get here: 1 at midnight, n after
 * {@code advanceDays(n)} or a skip across n midnights, and 0 when the date was set rather than lived
 * ({@code set(...)}, loading a save, a backwards device clock in real-time mode). Daily logic such as crops can
 * run {@code daysPassed} times.
 */
@PublicApi
public final class DayStarted {

    /** Days since the calendar's start, 0-based. */
    public int dayIndex;
    public int daysPassed;

    public DayStarted() {
    }

    public DayStarted(int dayIndex, int daysPassed) {
        this.dayIndex = dayIndex;
        this.daysPassed = daysPassed;
    }

    @Override
    public String toString() {
        return "DayStarted[" + dayIndex + ", passed " + daysPassed + "]";
    }
}
