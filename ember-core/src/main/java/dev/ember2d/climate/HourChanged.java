package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the clock enters a new hour (F-039); once per change, after a jump only for the hour landed in. */
@PublicApi
public final class HourChanged {

    /** The new hour, 0 to 23. */
    public int hour;

    public HourChanged() {
    }

    public HourChanged(int hour) {
        this.hour = hour;
    }

    @Override
    public String toString() {
        return "HourChanged[" + hour + "]";
    }
}
