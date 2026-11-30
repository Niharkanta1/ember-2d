package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * Where the climate's data is (F-039): JSON asset IDs. {@link #fromPrefix(String)} gives the engine's convention for
 * {@code EngineConfig.climate = "climate"}: {@code climate.calendar}, {@code climate.sky} and
 * {@code climate.weather}.
 */
@PublicApi
public final class ClimateSettings {

    /** The calendar's JSON asset ID. */
    public final String calendar;
    /** The sky's JSON asset ID; needed only when the sky is used. */
    public final String sky;
    /** The weather's JSON asset ID; the weather runs when the manifest lists it. */
    public final String weather;

    public ClimateSettings(String calendar, String sky, String weather) {
        this.calendar = Objects.requireNonNull(calendar, "calendar");
        this.sky = Objects.requireNonNull(sky, "sky");
        this.weather = Objects.requireNonNull(weather, "weather");
    }

    /** The asset IDs {@code <prefix>.calendar} and so on. */
    public static ClimateSettings fromPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("The climate prefix must be a non-empty asset ID prefix such as "
                    + "\"climate\" (was " + (prefix == null ? "null" : "\"" + prefix + "\"") + ")");
        }
        return new ClimateSettings(prefix + ".calendar", prefix + ".sky", prefix + ".weather");
    }
}
