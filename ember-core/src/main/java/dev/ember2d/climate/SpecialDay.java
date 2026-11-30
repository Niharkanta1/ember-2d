package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the clock arrives on a special day from the calendar (a festival), after its {@link DayStarted}. */
@PublicApi
public final class SpecialDay {

    public String id;

    public SpecialDay() {
    }

    public SpecialDay(String id) {
        this.id = id;
    }

    @Override
    public String toString() {
        return "SpecialDay[" + id + "]";
    }
}
