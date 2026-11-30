package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the year changes (F-039). */
@PublicApi
public final class YearChanged {

    public int from;
    public int to;

    public YearChanged() {
    }

    public YearChanged(int from, int to) {
        this.from = from;
        this.to = to;
    }

    @Override
    public String toString() {
        return "YearChanged[" + from + " -> " + to + "]";
    }
}
