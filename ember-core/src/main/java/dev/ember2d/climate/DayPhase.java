package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/**
 * The part of the day (F-039). With the calendar's twilight T (default 60 minutes) and the season's sunrise and
 * sunset: {@code DAWN} from sunrise - T to sunrise + T, {@code DAY} until sunset - T, {@code DUSK} until sunset + T,
 * {@code NIGHT} otherwise.
 */
@PublicApi
public enum DayPhase {
    NIGHT, DAWN, DAY, DUSK;

    /** Lower-case name, for the F3 line and logs. */
    public String label() {
        return switch (this) {
            case NIGHT -> "night";
            case DAWN -> "dawn";
            case DAY -> "day";
            case DUSK -> "dusk";
        };
    }
}
