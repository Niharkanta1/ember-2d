package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/** What falls from the sky (F-039). */
@PublicApi
public enum Precipitation {
    NONE, RAIN, SNOW, HAIL;

    static Precipitation parse(String name) {
        return switch (name) {
            case "none" -> NONE;
            case "rain" -> RAIN;
            case "snow" -> SNOW;
            case "hail" -> HAIL;
            default -> null;
        };
    }
}
