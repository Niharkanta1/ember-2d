package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the part of the day changes (F-039). */
@PublicApi
public final class DayPhaseChanged {

    public DayPhase from;
    public DayPhase to;

    public DayPhaseChanged() {
    }

    public DayPhaseChanged(DayPhase from, DayPhase to) {
        this.from = from;
        this.to = to;
    }

    @Override
    public String toString() {
        return "DayPhaseChanged[" + from + " -> " + to + "]";
    }
}
