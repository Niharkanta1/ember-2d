package dev.ember2d.climate;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * The calendar from {@code calendar.json} (F-039): seasons with their length, sunrise and sunset, weekday names, the
 * start date, special days and the clock's default speed. Immutable; parse with {@link #parse(JsonValue, String)}.
 *
 * <pre>
 * {"version": 1, "minutesPerSecond": 1.4, "twilightMinutes": 60,
 *  "seasons": [{"name": "spring", "days": 28, "sunrise": "06:00", "sunset": "20:00"}, ...],
 *  "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
 *  "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
 *  "special": [{"id": "spring_market", "season": "spring", "day": 13, "weather": "clear"}]}
 * </pre>
 *
 * The start date is the first weekday. {@code minutesPerSecond} (default 1.4) and {@code twilightMinutes}
 * (default 60) are optional; so are {@code special} and a special day's {@code weather}.
 */
@PublicApi
public final class Calendar {

    /** Game minutes in a day. */
    public static final int MINUTES_PER_DAY = 1440;
    /** The clock's default speed in game minutes per real second (a 17-minute day). */
    public static final float DEFAULT_SPEED = 1.4f;
    /** Default length of half of dawn and of dusk, in minutes. */
    public static final int DEFAULT_TWILIGHT = 60;

    private final String[] seasonNames;
    private final int[] seasonDays;
    private final int[] seasonStartDay;   // day of the year on which each season starts, 0-based
    private final int[] sunrise;
    private final int[] sunset;
    private final String[] weekdays;
    private final int yearLength;
    private final int startYear;
    private final int startDayOfYear;
    private final float startMinute;
    private final float minutesPerSecond;
    private final int twilight;
    private final String[] specialIds;
    private final int[] specialDayOfYear;
    private final String[] specialWeather;

    private Calendar(List<Season> seasons, List<String> weekdays, int startYear, int startDayOfYear, float startMinute,
            float minutesPerSecond, int twilight, List<Special> specials) {
        int n = seasons.size();
        seasonNames = new String[n];
        seasonDays = new int[n];
        seasonStartDay = new int[n];
        sunrise = new int[n];
        sunset = new int[n];
        int day = 0;
        for (int i = 0; i < n; i++) {
            Season s = seasons.get(i);
            seasonNames[i] = s.name;
            seasonDays[i] = s.days;
            seasonStartDay[i] = day;
            sunrise[i] = s.sunrise;
            sunset[i] = s.sunset;
            day += s.days;
        }
        yearLength = day;
        this.weekdays = weekdays.toArray(new String[0]);
        this.startYear = startYear;
        this.startDayOfYear = startDayOfYear;
        this.startMinute = startMinute;
        this.minutesPerSecond = minutesPerSecond;
        this.twilight = twilight;
        specialIds = new String[specials.size()];
        specialDayOfYear = new int[specials.size()];
        specialWeather = new String[specials.size()];
        for (int i = 0; i < specials.size(); i++) {
            Special s = specials.get(i);
            specialIds[i] = s.id;
            specialDayOfYear[i] = seasonStartDay[s.season] + s.day - 1;
            specialWeather[i] = s.weather;
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Seasons, weekdays, specials
    // ------------------------------------------------------------------------------------------------

    public int seasonCount() {
        return seasonNames.length;
    }

    public String seasonName(int seasonIndex) {
        return seasonNames[seasonIndex];
    }

    /** The index of a season by name, or -1. */
    public int seasonIndex(String name) {
        for (int i = 0; i < seasonNames.length; i++) {
            if (seasonNames[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    public int seasonDays(int seasonIndex) {
        return seasonDays[seasonIndex];
    }

    /** Sunrise in the season, in minutes of the day. */
    public int sunrise(int seasonIndex) {
        return sunrise[seasonIndex];
    }

    /** Sunset in the season, in minutes of the day. */
    public int sunset(int seasonIndex) {
        return sunset[seasonIndex];
    }

    /** Days in a year (all seasons). */
    public int yearLength() {
        return yearLength;
    }

    public int weekdayCount() {
        return weekdays.length;
    }

    public String weekday(int weekdayIndex) {
        return weekdays[weekdayIndex];
    }

    /** The clock's speed from the data, in game minutes per real second. */
    public float minutesPerSecond() {
        return minutesPerSecond;
    }

    /** Half the length of dawn and of dusk, in minutes. */
    public int twilightMinutes() {
        return twilight;
    }

    public int specialCount() {
        return specialIds.length;
    }

    public String specialId(int index) {
        return specialIds[index];
    }

    /** The weather a special day fixes, or null. */
    public String specialWeather(int index) {
        return specialWeather[index];
    }

    /** The weather fixed by a special day on this date, or null (for the forecast, I-1120). */
    public String specialWeatherOn(int dayIndex) {
        int doy = dayOfYear(dayIndex);
        for (int i = 0; i < specialIds.length; i++) {
            if (specialDayOfYear[i] == doy && specialWeather[i] != null) {
                return specialWeather[i];
            }
        }
        return null;
    }

    /** True when the special day with this ID falls on the date. */
    public boolean isSpecialDay(int dayIndex, String id) {
        int doy = dayOfYear(dayIndex);
        for (int i = 0; i < specialIds.length; i++) {
            if (specialDayOfYear[i] == doy && specialIds[i].equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** True when special day {@code index} falls on the date. */
    boolean isSpecial(int index, int dayIndex) {
        return specialDayOfYear[index] == dayOfYear(dayIndex);
    }

    // ------------------------------------------------------------------------------------------------
    // Date arithmetic: dayIndex is days since the start date, 0-based
    // ------------------------------------------------------------------------------------------------

    public int startYear() {
        return startYear;
    }

    /** Minute of the day the clock starts at. */
    public float startMinute() {
        return startMinute;
    }

    private long absoluteDay(int dayIndex) {
        return (long) startDayOfYear + dayIndex;
    }

    public int year(int dayIndex) {
        return startYear + (int) Math.floorDiv(absoluteDay(dayIndex), yearLength);
    }

    /** Day of the year, 0-based. */
    public int dayOfYear(int dayIndex) {
        return Math.floorMod(absoluteDay(dayIndex), yearLength);
    }

    public int seasonIndexOf(int dayIndex) {
        int doy = dayOfYear(dayIndex);
        for (int i = seasonNames.length - 1; i > 0; i--) {
            if (doy >= seasonStartDay[i]) {
                return i;
            }
        }
        return 0;
    }

    /** Day of the season, 1-based. */
    public int dayOfSeason(int dayIndex) {
        return dayOfYear(dayIndex) - seasonStartDay[seasonIndexOf(dayIndex)] + 1;
    }

    public int weekdayIndexOf(int dayIndex) {
        return Math.floorMod(dayIndex, weekdays.length);
    }

    /**
     * The day index of a date.
     *
     * @throws IllegalArgumentException for a season or day out of range, or a date before the start
     */
    public int dayIndexOf(int year, int seasonIndex, int day) {
        if (seasonIndex < 0 || seasonIndex >= seasonNames.length) {
            throw new IllegalArgumentException("Season index " + seasonIndex + " is not 0 to " + (seasonNames.length - 1));
        }
        if (day < 1 || day > seasonDays[seasonIndex]) {
            throw new IllegalArgumentException("Day " + day + " is not 1 to " + seasonDays[seasonIndex] + " in "
                    + seasonNames[seasonIndex]);
        }
        long absolute = (long) (year - startYear) * yearLength + seasonStartDay[seasonIndex] + day - 1;
        long index = absolute - startDayOfYear;
        if (index < 0 || index > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Year " + year + " " + seasonNames[seasonIndex] + " " + day
                    + " is before the calendar's start or too far after it");
        }
        return (int) index;
    }

    /** The part of the day at a minute of a day in a season. */
    public DayPhase phase(int seasonIndex, float minuteOfDay) {
        int rise = sunrise[seasonIndex];
        int set = sunset[seasonIndex];
        if (minuteOfDay < rise - twilight || minuteOfDay >= set + twilight) {
            return DayPhase.NIGHT;
        }
        if (minuteOfDay < rise + twilight) {
            return DayPhase.DAWN;
        }
        return minuteOfDay < set - twilight ? DayPhase.DAY : DayPhase.DUSK;
    }

    /**
     * The next minute after {@code minuteOfDay} (exclusive) at which the part of the day changes in the season, or
     * {@link #MINUTES_PER_DAY} if none is left in the day.
     */
    int nextPhaseBoundary(int seasonIndex, float minuteOfDay) {
        int rise = sunrise[seasonIndex];
        int set = sunset[seasonIndex];
        // ascending (validated); no array, this runs every frame
        if (rise - twilight > minuteOfDay) {
            return rise - twilight;
        }
        if (rise + twilight > minuteOfDay) {
            return rise + twilight;
        }
        if (set - twilight > minuteOfDay) {
            return set - twilight;
        }
        return set + twilight > minuteOfDay ? set + twilight : MINUTES_PER_DAY;
    }

    // ------------------------------------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------------------------------------

    private record Season(String name, int days, int sunrise, int sunset) {
    }

    private record Special(String id, int season, int day, String weather) {
    }

    /**
     * Parses and validates calendar JSON.
     *
     * @param file named in error messages
     * @throws ClimateDataException listing every problem with its JSON path
     */
    public static Calendar parse(JsonValue json, String file) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ClimateDataException(file, List.of("the file must hold a JSON object"));
        }
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        float speed = number(json, "minutesPerSecond", DEFAULT_SPEED, "", problems);
        if (!(speed >= 0f) || Float.isInfinite(speed)) {
            problems.add("minutesPerSecond: must be a finite number >= 0 (was " + speed + ")");
        }
        int twilight = (int) number(json, "twilightMinutes", DEFAULT_TWILIGHT, "", problems);
        if (twilight < 0 || twilight > 240) {
            problems.add("twilightMinutes: must be 0 to 240 (was " + twilight + ")");
        }

        List<Season> seasons = new ArrayList<>();
        JsonValue seasonsJson = json.get("seasons");
        if (seasonsJson == null || !seasonsJson.isArray() || seasonsJson.size == 0) {
            problems.add("seasons: must be a non-empty array");
        } else {
            int i = 0;
            for (JsonValue s = seasonsJson.child; s != null; s = s.next, i++) {
                String path = "seasons[" + i + "]";
                if (!s.isObject()) {
                    problems.add(path + ": must be an object");
                    continue;
                }
                String name = string(s, "name", path, problems);
                int days = (int) number(s, "days", -1, path + ".", problems);
                if (days < 1 && s.has("days")) {
                    problems.add(path + ".days: must be at least 1");
                }
                int rise = time(s, "sunrise", path, problems);
                int set = time(s, "sunset", path, problems);
                if (rise >= 0 && set >= 0 && twilight >= 0) {
                    if (rise - twilight < 0) {
                        problems.add(path + ".sunrise: dawn would start before midnight (sunrise - twilight < 00:00)");
                    }
                    if (rise + twilight >= set - twilight) {
                        problems.add(path + ".sunset: must be more than twice the twilight (" + twilight
                                + " min) after sunrise");
                    }
                    if (set + twilight > MINUTES_PER_DAY) {
                        problems.add(path + ".sunset: dusk would end after midnight (sunset + twilight > 24:00)");
                    }
                }
                if (name != null) {
                    for (Season other : seasons) {
                        if (other.name.equals(name)) {
                            problems.add(path + ".name: \"" + name + "\" is used twice");
                        }
                    }
                }
                seasons.add(new Season(name == null ? "?" : name, Math.max(days, 1), rise, set));
            }
        }

        List<String> weekdays = new ArrayList<>();
        JsonValue weekdaysJson = json.get("weekdays");
        if (weekdaysJson == null || !weekdaysJson.isArray() || weekdaysJson.size == 0) {
            problems.add("weekdays: must be a non-empty array of names");
        } else {
            int i = 0;
            for (JsonValue w = weekdaysJson.child; w != null; w = w.next, i++) {
                if (!w.isString() || w.asString().isBlank()) {
                    problems.add("weekdays[" + i + "]: must be a non-empty string");
                } else {
                    weekdays.add(w.asString());
                }
            }
        }

        int startYear = 1;
        int startSeason = 0;
        int startDay = 1;
        int startTime = 360;
        JsonValue start = json.get("start");
        if (start == null || !start.isObject()) {
            problems.add("start: must be an object with year, season, day and time");
        } else {
            startYear = (int) number(start, "year", 1, "start.", problems);
            startSeason = seasonRef(start, "start", seasons, problems);
            startDay = (int) number(start, "day", 1, "start.", problems);
            if (startSeason >= 0 && (startDay < 1 || startDay > seasons.get(startSeason).days)) {
                problems.add("start.day: must be 1 to " + seasons.get(startSeason).days + " (was " + startDay + ")");
            }
            int t = start.has("time") ? time(start, "time", "start", problems) : 360;
            startTime = Math.max(t, 0);
        }

        List<Special> specials = new ArrayList<>();
        JsonValue specialJson = json.get("special");
        if (specialJson != null) {
            if (!specialJson.isArray()) {
                problems.add("special: must be an array");
            } else {
                int i = 0;
                for (JsonValue s = specialJson.child; s != null; s = s.next, i++) {
                    String path = "special[" + i + "]";
                    if (!s.isObject()) {
                        problems.add(path + ": must be an object");
                        continue;
                    }
                    String id = string(s, "id", path, problems);
                    int season = seasonRef(s, path, seasons, problems);
                    int day = (int) number(s, "day", -1, path + ".", problems);
                    if (season >= 0 && (day < 1 || day > seasons.get(season).days)) {
                        problems.add(path + ".day: must be 1 to " + seasons.get(season).days + " (was " + day + ")");
                    }
                    String weather = null;
                    JsonValue w = s.get("weather");
                    if (w != null) {
                        if (!w.isString() || w.asString().isBlank()) {
                            problems.add(path + ".weather: must be a weather type name");
                        } else {
                            weather = w.asString();
                        }
                    }
                    if (id != null && season >= 0 && day >= 1) {
                        specials.add(new Special(id, season, day, weather));
                    }
                }
            }
        }

        if (!problems.isEmpty()) {
            throw new ClimateDataException(file, problems);
        }
        int startDayOfYear = startDay - 1;
        for (int i = 0; i < startSeason; i++) {
            startDayOfYear += seasons.get(i).days;
        }
        return new Calendar(seasons, weekdays, startYear, startDayOfYear, startTime, speed, twilight, specials);
    }

    private static int seasonRef(JsonValue object, String path, List<Season> seasons, List<String> problems) {
        JsonValue v = object.get("season");
        if (v == null || !v.isString()) {
            problems.add(path + ".season: must be a season name");
            return -1;
        }
        for (int i = 0; i < seasons.size(); i++) {
            if (seasons.get(i).name.equals(v.asString())) {
                return i;
            }
        }
        problems.add(path + ".season: unknown season \"" + v.asString() + "\"");
        return -1;
    }

    private static String string(JsonValue object, String key, String path, List<String> problems) {
        JsonValue v = object.get(key);
        if (v == null || !v.isString() || v.asString().isBlank()) {
            problems.add(path + "." + key + ": must be a non-empty string");
            return null;
        }
        return v.asString();
    }

    private static float number(JsonValue object, String key, float defaultValue, String prefix,
            List<String> problems) {
        JsonValue v = object.get(key);
        if (v == null) {
            if (defaultValue < 0) {
                problems.add(prefix + key + ": is missing");
            }
            return defaultValue;
        }
        if (!v.isNumber()) {
            problems.add(prefix + key + ": must be a number");
            return defaultValue;
        }
        return v.asFloat();
    }

    /** "HH:MM" to minutes, or -1 (and a problem). */
    private static int time(JsonValue object, String key, String path, List<String> problems) {
        JsonValue v = object.get(key);
        int minutes = v != null && v.isString() ? parseTime(v.asString()) : -1;
        if (minutes < 0) {
            problems.add(path + "." + key + ": must be a time \"HH:MM\" from 00:00 to 23:59");
        }
        return minutes;
    }

    /** "HH:MM" to minutes of the day, or -1. */
    static int parseTime(String text) {
        int colon = text.indexOf(':');
        if (colon < 1 || colon != text.length() - 3) {
            return -1;
        }
        try {
            int h = Integer.parseInt(text.substring(0, colon));
            int m = Integer.parseInt(text.substring(colon + 1));
            return h >= 0 && h < 24 && m >= 0 && m < 60 ? h * 60 + m : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
