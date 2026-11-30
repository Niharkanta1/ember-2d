package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** Queued when the weather starts changing (F-039): a transition from one type to another begins. */
@PublicApi
public final class WeatherChanged {

    public String from;
    public String to;

    public WeatherChanged() {
    }

    public WeatherChanged(String from, String to) {
        this.from = from;
        this.to = to;
    }

    @Override
    public String toString() {
        return "WeatherChanged[" + from + " -> " + to + "]";
    }
}
