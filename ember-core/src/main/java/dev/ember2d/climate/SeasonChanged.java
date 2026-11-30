package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the season changes (F-039); names as in the calendar. */
@PublicApi
public final class SeasonChanged {

    public String from;
    public String to;

    public SeasonChanged() {
    }

    public SeasonChanged(String from, String to) {
        this.from = from;
        this.to = to;
    }

    @Override
    public String toString() {
        return "SeasonChanged[" + from + " -> " + to + "]";
    }
}
