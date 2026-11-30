package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;
import dev.ember2d.event.EventBus;
import dev.ember2d.save.SaveData;
import java.util.Objects;

/**
 * The in-game clock and calendar date (F-039): time of day in game minutes (0 to 1440), the day, weekday, season and
 * year, and the part of the day. Owned by {@link Climate}; can also be used alone.
 *
 * <p><b>Running:</b> {@link #update(float)} advances the clock by the game's scaled frame delta times
 * {@link #speed()} (game minutes per real second), so it stops with the game's pause and follows its time scale.
 * In real-time mode it follows the device's local time instead, paused or not.
 *
 * <p><b>Events</b> (queued): {@link DayStarted}, {@link SeasonChanged}, {@link YearChanged}, {@link SpecialDay},
 * {@link HourChanged}, {@link DayPhaseChanged}, in that order when several change at once. While running, every
 * crossing fires (a fast clock crossing two hours in one frame fires two {@code HourChanged}). A jump
 * ({@link #skipTo}, {@link #advanceDays}, {@link #set}, loading, a real-time snap, or a frame that moves more than a
 * day) fires each kind at most once, with the values landed on; {@link DayStarted#daysPassed} says how many days
 * were lived.
 */
@PublicApi
public final class GameClock {

    /** In real-time mode, a device clock change larger than this (minutes, or any step back) snaps as a jump. */
    static final double REAL_TIME_SNAP_MINUTES = 2.0;
    static final int SAVE_VERSION = 1;
    private static final long MILLIS_PER_DAY = 86_400_000L;

    private final EventBus events;
    private final DeviceClock device;
    private Calendar calendar;

    private int dayIndex;
    private double minute;
    private float speed;
    private boolean realTime;
    private long realAnchor;   // device day number - dayIndex

    // the date of dayIndex
    private int seasonIndex;
    private int year;

    // what listeners last heard
    private int lastDay;
    private int lastHour;
    private DayPhase lastPhase;
    private String lastSeason;
    private int lastYear;

    public GameClock(Calendar calendar, EventBus events) {
        this(calendar, events, DeviceClock.system());
    }

    GameClock(Calendar calendar, EventBus events, DeviceClock device) {
        this.calendar = Objects.requireNonNull(calendar, "calendar");
        this.events = Objects.requireNonNull(events, "events");
        this.device = Objects.requireNonNull(device, "device");
        speed = calendar.minutesPerSecond();
        minute = calendar.startMinute();
        refreshDate();
        remember();
    }

    // ------------------------------------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------------------------------------

    public Calendar calendar() {
        return calendar;
    }

    /** Minutes since midnight, 0 (inclusive) to 1440 (exclusive). */
    public float minuteOfDay() {
        return (float) minute;
    }

    public int hour() {
        return (int) (minute / 60.0);
    }

    public int minute() {
        return (int) minute % 60;
    }

    /** Day of the season, 1-based. */
    public int day() {
        return calendar.dayOfSeason(dayIndex);
    }

    /** Days since the calendar's start, 0-based. */
    public int dayIndex() {
        return dayIndex;
    }

    /** Game minutes since the calendar's start (for timers that span days). */
    public double totalMinutes() {
        return dayIndex * (double) Calendar.MINUTES_PER_DAY + minute;
    }

    public String weekday() {
        return calendar.weekday(calendar.weekdayIndexOf(dayIndex));
    }

    public int weekdayIndex() {
        return calendar.weekdayIndexOf(dayIndex);
    }

    public String season() {
        return calendar.seasonName(seasonIndex);
    }

    public int seasonIndex() {
        return seasonIndex;
    }

    public int year() {
        return year;
    }

    public DayPhase phase() {
        return calendar.phase(seasonIndex, (float) minute);
    }

    /** True when the calendar's special day with this ID is today. */
    public boolean isSpecialDay(String id) {
        return calendar.isSpecialDay(dayIndex, id);
    }

    /** Game minutes per real second. */
    public float speed() {
        return speed;
    }

    public boolean isRealTime() {
        return realTime;
    }

    // ------------------------------------------------------------------------------------------------
    // Changing
    // ------------------------------------------------------------------------------------------------

    /**
     * Sets the speed in game minutes per real second (0 stops the clock).
     *
     * @throws IllegalArgumentException for a negative, infinite or NaN speed
     */
    public void setSpeed(float gameMinutesPerSecond) {
        if (!(gameMinutesPerSecond >= 0f) || Float.isInfinite(gameMinutesPerSecond)) {
            throw new IllegalArgumentException("Clock speed must be a finite number >= 0 (was " + gameMinutesPerSecond
                    + ")");
        }
        speed = gameMinutesPerSecond;
    }

    /**
     * Sets the date and time (a jump; {@link DayStarted#daysPassed} is 0).
     *
     * @throws IllegalArgumentException for a date out of range or before the calendar's start, or a minute outside
     *     0 to 1440 (exclusive)
     */
    public void set(int year, int seasonIndex, int day, float minuteOfDay) {
        checkMinute(minuteOfDay);
        int index = calendar.dayIndexOf(year, seasonIndex, day);
        dayIndex = index;
        minute = minuteOfDay;
        refreshDate();
        publish(0);
    }

    /**
     * Moves forward to the next {@code hour:minute}: later today, or tomorrow if that time has passed or is now
     * (sleeping). A jump.
     *
     * @throws IllegalArgumentException for an hour outside 0..23 or a minute outside 0..59
     */
    public void skipTo(int hour, int minute) {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException("skipTo needs an hour 0..23 and a minute 0..59 (was " + hour + ":"
                    + minute + ")");
        }
        int target = hour * 60 + minute;
        int days = target <= this.minute ? 1 : 0;
        dayIndex += days;
        this.minute = target;
        refreshDate();
        publish(days);
    }

    /**
     * Moves forward whole days, keeping the time of day. A jump; {@link DayStarted#daysPassed} is {@code days}.
     *
     * @throws IllegalArgumentException for a negative count
     */
    public void advanceDays(int days) {
        if (days < 0) {
            throw new IllegalArgumentException("advanceDays needs days >= 0 (was " + days + ")");
        }
        if (days == 0) {
            return;
        }
        dayIndex += days;
        refreshDate();
        publish(days);
    }

    /**
     * Follows the device's local time (true) or runs on game time at {@link #speed()} (false). Turning it on snaps
     * the time of day to the device's (a jump) and keeps today's date; from then on the date moves with the
     * device's date.
     */
    public void setRealTime(boolean followDeviceClock) {
        if (followDeviceClock == realTime) {
            return;
        }
        realTime = followDeviceClock;
        if (realTime) {
            realAnchor = Math.floorDiv(device.localMillis(), MILLIS_PER_DAY) - dayIndex;
            followDevice();
        }
    }

    /** Advances the clock; the engine calls it through {@link Climate#update(float)} with the scaled frame delta. */
    public void update(float delta) {
        if (realTime) {
            followDevice();
            return;
        }
        double advance = (double) delta * speed;
        if (!(advance > 0.0)) {
            return;
        }
        if (advance > Calendar.MINUTES_PER_DAY) {
            jumpForward(advance);
        } else {
            run(advance);
        }
    }

    /** Uses changed calendar data (hot reload), keeping the day index and time. */
    void setCalendar(Calendar calendar) {
        this.calendar = Objects.requireNonNull(calendar, "calendar");
        refreshDate();
        publish(0);
    }

    // ------------------------------------------------------------------------------------------------
    // Saves
    // ------------------------------------------------------------------------------------------------

    void write(SaveData data) {
        data.set("version", SAVE_VERSION);
        data.set("dayIndex", dayIndex);
        data.set("minute", (float) minute);
        data.set("speed", speed);
        data.set("realTime", realTime);
        data.set("realAnchor", (int) realAnchor);
    }

    void read(SaveData data, String where) {
        int version = data.getInt("version", 0);
        if (version != SAVE_VERSION) {
            throw new IllegalArgumentException(where + ".version: " + version + " is not a known clock save version "
                    + "(" + SAVE_VERSION + ")");
        }
        int day = data.getInt("dayIndex", 0);
        float m = data.getFloat("minute", calendar.startMinute());
        if (day < 0 || !(m >= 0f && m < Calendar.MINUTES_PER_DAY)) {
            throw new IllegalArgumentException(where + ": dayIndex " + day + " or minute " + m + " is out of range");
        }
        dayIndex = day;
        minute = m;
        setSpeed(data.getFloat("speed", calendar.minutesPerSecond()));
        realTime = data.getBool("realTime", false);
        realAnchor = data.getInt("realAnchor", 0);
        refreshDate();
        publish(0);
        if (realTime) {
            followDevice();
        }
    }

    // ------------------------------------------------------------------------------------------------
    // F3 line
    // ------------------------------------------------------------------------------------------------

    /** Appends "Spring 12 (Tue) 14:32, day". */
    public void describe(StringBuilder out) {
        String s = season();
        out.append(Character.toUpperCase(s.charAt(0))).append(s, 1, s.length()).append(' ').append(day());
        String w = weekday();
        out.append(" (").append(Character.toUpperCase(w.charAt(0))).append(w, 1, w.length()).append(") ");
        int h = hour();
        int m = minute();
        if (h < 10) {
            out.append('0');
        }
        out.append(h).append(':');
        if (m < 10) {
            out.append('0');
        }
        out.append(m).append(", ").append(phase().label());
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder("GameClock[");
        describe(b);
        return b.append(", year ").append(year).append(']').toString();
    }

    // ------------------------------------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------------------------------------

    /** Runs forward up to a day, stopping at every hour, phase change and midnight to fire its events. */
    private void run(double remaining) {
        while (remaining > 0.0) {
            double nextHour = (Math.floor(minute / 60.0) + 1.0) * 60.0;
            double boundary = Math.min(nextHour, calendar.nextPhaseBoundary(seasonIndex, (float) minute));
            double step = boundary - minute;
            if (remaining < step) {
                minute += remaining;
                return;
            }
            remaining -= step;
            minute = boundary;
            int days = 0;
            if (minute >= Calendar.MINUTES_PER_DAY) {
                minute -= Calendar.MINUTES_PER_DAY;
                dayIndex++;
                days = 1;
                refreshDate();
            }
            publish(days);
        }
    }

    private void jumpForward(double advance) {
        double total = minute + advance;
        int days = (int) Math.floor(total / Calendar.MINUTES_PER_DAY);
        dayIndex += days;
        minute = total - days * (double) Calendar.MINUTES_PER_DAY;
        refreshDate();
        publish(days);
    }

    private void followDevice() {
        long local = device.localMillis();
        long deviceDay = Math.floorDiv(local, MILLIS_PER_DAY);
        double deviceMinute = Math.floorMod(local, MILLIS_PER_DAY) / 60_000.0;
        long targetDay = deviceDay - realAnchor;
        if (targetDay < 0) {   // the device clock went back before the calendar's start
            realAnchor = deviceDay;
            targetDay = 0;
        }
        double delta = (targetDay - dayIndex) * (double) Calendar.MINUTES_PER_DAY + deviceMinute - minute;
        if (delta >= 0.0 && delta <= REAL_TIME_SNAP_MINUTES) {
            run(delta);
            return;
        }
        int passed = (int) Math.max(0L, targetDay - dayIndex);
        dayIndex = (int) Math.min(targetDay, Integer.MAX_VALUE);
        minute = Math.min(deviceMinute, Calendar.MINUTES_PER_DAY - 1e-6);
        refreshDate();
        publish(passed);
    }

    private void refreshDate() {
        seasonIndex = calendar.seasonIndexOf(dayIndex);
        year = calendar.year(dayIndex);
    }

    /** Queues the events for everything that changed since listeners last heard. */
    private void publish(int daysPassed) {
        if (dayIndex != lastDay) {
            events.queue(new DayStarted(dayIndex, daysPassed));
        }
        String season = calendar.seasonName(seasonIndex);
        if (!season.equals(lastSeason)) {
            events.queue(new SeasonChanged(lastSeason, season));
        }
        if (year != lastYear) {
            events.queue(new YearChanged(lastYear, year));
        }
        if (dayIndex != lastDay) {
            for (int i = 0; i < calendar.specialCount(); i++) {
                if (calendar.isSpecial(i, dayIndex)) {
                    events.queue(new SpecialDay(calendar.specialId(i)));
                }
            }
        }
        int h = hour();
        if (h != lastHour) {
            events.queue(new HourChanged(h));
        }
        DayPhase p = phase();
        if (p != lastPhase) {
            events.queue(new DayPhaseChanged(lastPhase, p));
        }
        remember();
    }

    private void remember() {
        lastDay = dayIndex;
        lastHour = hour();
        lastPhase = phase();
        lastSeason = calendar.seasonName(seasonIndex);
        lastYear = year;
    }

    private static void checkMinute(float minuteOfDay) {
        if (!(minuteOfDay >= 0f && minuteOfDay < Calendar.MINUTES_PER_DAY)) {
            throw new IllegalArgumentException("minuteOfDay must be 0 to 1440 (exclusive), was " + minuteOfDay);
        }
    }
}
