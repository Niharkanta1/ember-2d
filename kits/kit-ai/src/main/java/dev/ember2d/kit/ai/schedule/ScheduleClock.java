package dev.ember2d.kit.ai.schedule;

import dev.ember2d.climate.GameClock;
import dev.ember2d.climate.Weather;
import dev.ember2d.core.PublicApi;
import dev.ember2d.save.WorldFlags;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * What routines read about the day (F-038): F-039's clock (time, weekday, season, special days), its weather and the
 * world flags. Weather and flags are optional.
 */
@PublicApi
public final class ScheduleClock {

    private final GameClock clock;
    private final Supplier<String> weather;
    private final WorldFlags flags;

    /**
     * @param weather the current weather, or null (routines with a weather condition never hold)
     * @param flags the world flags, or null (flag conditions read false)
     */
    public ScheduleClock(GameClock clock, Weather weather, WorldFlags flags) {
        this(clock, weather == null ? null : weather::current, flags);
    }

    /** With the weather's name from elsewhere (a game's own weather, tests); null for none. */
    public ScheduleClock(GameClock clock, Supplier<String> weather, WorldFlags flags) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.weather = weather;
        this.flags = flags;
    }

    public GameClock clock() {
        return clock;
    }

    public float minuteOfDay() {
        return clock.minuteOfDay();
    }

    public int dayIndex() {
        return clock.dayIndex();
    }

    /** Game minutes per real second (at least a tiny amount, so travel times stay finite). */
    public float speed() {
        return Math.max(1e-3f, clock.speed());
    }

    public String weekday() {
        return clock.weekday();
    }

    public String season() {
        return clock.season();
    }

    public String weather() {
        return weather == null ? null : weather.get();
    }

    public boolean festival(String id) {
        return clock.isSpecialDay(id);
    }

    public boolean flag(String name) {
        return flags != null && flags.getBool(name, false);
    }
}
