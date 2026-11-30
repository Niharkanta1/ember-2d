package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code sky.json} parsed and resolved against a calendar (F-039, I-1110): per season, keyframes at minutes of the
 * day in ascending order.
 *
 * <pre>
 * {"version": 1,
 *  "keyframes": [{"at": "midnight", "ambient": "#1c2448", "ambientIntensity": 0.25,
 *                 "sun": {"color": "#000000", "intensity": 0, "elevation": 0.1, "shadowLength": 4},
 *                 "grade": {"exposure": 1, "temperature": -0.3, "saturation": 0.8}},
 *                {"at": "sunrise-60", ...}, {"at": "noon", ...}, {"at": "sunset+60", ...}],
 *  "sun": {"angleAtSunrise": 180, "angleAtSunset": 360},
 *  "moon": {"color": "#8090c0", "intensity": 0.15, "angle": 250, "elevation": 0.5, "shadowLength": 2},
 *  "seasons": {"winter": {"keyframes": [...]}}}
 * </pre>
 *
 * {@code at} is {@code sunrise}, {@code sunset}, {@code noon} (halfway between them), {@code midnight} or
 * {@code HH:MM}, optionally followed by {@code +N} or {@code -N} minutes. Between keyframes values blend linearly;
 * after the last keyframe they blend to the first across midnight.
 */
final class SkyData {

    static final class Keyframe {
        final String at;
        final Color ambient = new Color();
        float ambientIntensity;
        final Color sunColor = new Color(Color.WHITE);
        float sunIntensity;
        float elevation = 0.6f;
        float shadowLength = 1f;
        float exposure = 1f;
        float temperature;
        float saturation = 1f;

        Keyframe(String at) {
            this.at = at;
        }
    }

    /** One season's keyframes, ascending. */
    static final class Track {
        final float[] minutes;
        final Keyframe[] frames;

        Track(float[] minutes, Keyframe[] frames) {
            this.minutes = minutes;
            this.frames = frames;
        }
    }

    final Track[] tracks;   // per season index
    final float angleAtSunrise;
    final float angleAtSunset;
    final Color moonColor = new Color(0.5f, 0.56f, 0.75f, 1f);
    final float moonIntensity;
    final float moonAngle;
    final float moonElevation;
    final float moonShadowLength;

    private SkyData(Track[] tracks, float angleAtSunrise, float angleAtSunset, Color moonColor, float moonIntensity,
            float moonAngle, float moonElevation, float moonShadowLength) {
        this.tracks = tracks;
        this.angleAtSunrise = angleAtSunrise;
        this.angleAtSunset = angleAtSunset;
        this.moonColor.set(moonColor);
        this.moonIntensity = moonIntensity;
        this.moonAngle = moonAngle;
        this.moonElevation = moonElevation;
        this.moonShadowLength = moonShadowLength;
    }

    /**
     * Parses, validates and resolves the keyframes of every season of the calendar.
     *
     * @throws ClimateDataException listing every problem with its JSON path
     */
    static SkyData parse(JsonValue json, String file, Calendar calendar) {
        if (json == null || !json.isObject()) {
            throw new ClimateDataException(file, List.of("the file must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        List<Keyframe> base = keyframes(json.get("keyframes"), "keyframes", problems);

        float rise = 180f;
        float set = 360f;
        JsonValue sun = json.get("sun");
        if (sun != null) {
            if (!sun.isObject()) {
                problems.add("sun: must be an object");
            } else {
                rise = number(sun, "angleAtSunrise", rise, "sun", problems);
                set = number(sun, "angleAtSunset", set, "sun", problems);
            }
        }

        Color moonColor = new Color(0.5f, 0.56f, 0.75f, 1f);
        float moonIntensity = 0f;
        float moonAngle = 250f;
        float moonElevation = 0.5f;
        float moonShadow = 2f;
        JsonValue moon = json.get("moon");
        if (moon != null) {
            if (!moon.isObject()) {
                problems.add("moon: must be an object");
            } else {
                color(moon, "color", moonColor, "moon", problems);
                moonIntensity = number(moon, "intensity", moonIntensity, "moon", problems);
                moonAngle = number(moon, "angle", moonAngle, "moon", problems);
                moonElevation = number(moon, "elevation", moonElevation, "moon", problems);
                moonShadow = number(moon, "shadowLength", moonShadow, "moon", problems);
                if (moonIntensity < 0f) {
                    problems.add("moon.intensity: must be >= 0");
                }
            }
        }

        List<List<Keyframe>> perSeason = new ArrayList<>();
        for (int i = 0; i < calendar.seasonCount(); i++) {
            perSeason.add(base);
        }
        List<String> overridePaths = new ArrayList<>();
        for (int i = 0; i < calendar.seasonCount(); i++) {
            overridePaths.add("keyframes");
        }
        JsonValue seasons = json.get("seasons");
        if (seasons != null) {
            if (!seasons.isObject()) {
                problems.add("seasons: must be an object of season name to {\"keyframes\": [...]}");
            } else {
                for (JsonValue s = seasons.child; s != null; s = s.next) {
                    int index = calendar.seasonIndex(s.name);
                    String path = "seasons." + s.name;
                    if (index < 0) {
                        problems.add(path + ": unknown season (the calendar has " + seasonNames(calendar) + ")");
                        continue;
                    }
                    if (!s.isObject()) {
                        problems.add(path + ": must be an object with \"keyframes\"");
                        continue;
                    }
                    perSeason.set(index, keyframes(s.get("keyframes"), path + ".keyframes", problems));
                    overridePaths.set(index, path + ".keyframes");
                }
            }
        }

        Track[] tracks = new Track[calendar.seasonCount()];
        for (int i = 0; i < tracks.length; i++) {
            tracks[i] = resolve(perSeason.get(i), overridePaths.get(i), calendar, i, problems);
        }
        if (!problems.isEmpty()) {
            throw new ClimateDataException(file, problems);
        }
        return new SkyData(tracks, rise, set, moonColor, moonIntensity, moonAngle, moonElevation, moonShadow);
    }

    private static Track resolve(List<Keyframe> frames, String path, Calendar calendar, int season,
            List<String> problems) {
        float[] minutes = new float[frames.size()];
        for (int k = 0; k < frames.size(); k++) {
            Keyframe f = frames.get(k);
            int m = resolveTime(f.at, calendar, season);
            String where = path + "[" + k + "].at";
            if (m == Integer.MIN_VALUE) {
                continue;   // reported while parsing
            }
            if (m < 0 || m >= Calendar.MINUTES_PER_DAY) {
                problems.add(where + ": \"" + f.at + "\" falls outside the day in " + calendar.seasonName(season)
                        + " (" + clock(m) + ")");
                continue;
            }
            minutes[k] = m;
            if (k > 0 && m <= minutes[k - 1]) {
                problems.add(where + ": \"" + f.at + "\" is " + clock(m) + " in " + calendar.seasonName(season)
                        + ", not after the keyframe before it (" + clock((int) minutes[k - 1]) + "); keyframes must "
                        + "be in time order");
            }
        }
        return new Track(minutes, frames.toArray(new Keyframe[0]));
    }

    private static List<Keyframe> keyframes(JsonValue array, String path, List<String> problems) {
        List<Keyframe> out = new ArrayList<>();
        if (array == null || !array.isArray() || array.size == 0) {
            problems.add(path + ": must be a non-empty array");
            return out;
        }
        int i = 0;
        for (JsonValue v = array.child; v != null; v = v.next, i++) {
            String p = path + "[" + i + "]";
            if (!v.isObject()) {
                problems.add(p + ": must be an object");
                continue;
            }
            JsonValue at = v.get("at");
            String atText = at != null && at.isString() ? at.asString().replace(" ", "") : null;
            if (atText == null || resolveTime(atText, null, 0) == Integer.MIN_VALUE) {
                problems.add(p + ".at: must be sunrise, sunset, noon, midnight or HH:MM, optionally +N or -N minutes");
                atText = "?";   // resolves to nothing: reported once, here
            }
            Keyframe f = new Keyframe(atText);
            if (!v.has("ambient")) {
                problems.add(p + ".ambient: is missing");
            }
            color(v, "ambient", f.ambient, p, problems);
            if (!v.has("ambientIntensity")) {
                problems.add(p + ".ambientIntensity: is missing");
            }
            f.ambientIntensity = number(v, "ambientIntensity", 1f, p, problems);
            JsonValue sun = v.get("sun");
            if (sun != null) {
                color(sun, "color", f.sunColor, p + ".sun", problems);
                f.sunIntensity = number(sun, "intensity", f.sunIntensity, p + ".sun", problems);
                f.elevation = number(sun, "elevation", f.elevation, p + ".sun", problems);
                f.shadowLength = number(sun, "shadowLength", f.shadowLength, p + ".sun", problems);
            }
            JsonValue grade = v.get("grade");
            if (grade != null) {
                f.exposure = number(grade, "exposure", f.exposure, p + ".grade", problems);
                f.temperature = number(grade, "temperature", f.temperature, p + ".grade", problems);
                f.saturation = number(grade, "saturation", f.saturation, p + ".grade", problems);
            }
            if (f.ambientIntensity < 0f || f.sunIntensity < 0f) {
                problems.add(p + ": intensities must be >= 0");
            }
            out.add(f);
        }
        return out;
    }

    /**
     * Minutes of the day for an {@code at} text in a season; with a null calendar only checks the syntax (returns 0).
     * {@link Integer#MIN_VALUE} for bad syntax.
     */
    static int resolveTime(String at, Calendar calendar, int season) {
        int split = Math.max(at.lastIndexOf('+'), at.lastIndexOf('-'));
        String head = split > 0 ? at.substring(0, split) : at;
        int offset = 0;
        if (split > 0) {
            String n = at.substring(split + 1);
            if (n.isEmpty()) {
                return Integer.MIN_VALUE;
            }
            for (int i = 0; i < n.length(); i++) {
                if (n.charAt(i) < '0' || n.charAt(i) > '9') {
                    return Integer.MIN_VALUE;
                }
            }
            offset = Integer.parseInt(n) * (at.charAt(split) == '-' ? -1 : 1);
        }
        int base;
        switch (head) {
            case "midnight" -> base = 0;
            case "sunrise" -> base = calendar == null ? 0 : calendar.sunrise(season);
            case "sunset" -> base = calendar == null ? 0 : calendar.sunset(season);
            case "noon" -> base = calendar == null ? 0 : (calendar.sunrise(season) + calendar.sunset(season)) / 2;
            default -> {
                base = Calendar.parseTime(head);
                if (base < 0) {
                    return Integer.MIN_VALUE;
                }
            }
        }
        return base + offset;
    }

    private static String clock(int minutes) {
        int m = Math.floorMod(minutes, Calendar.MINUTES_PER_DAY);
        String sign = minutes < 0 ? "-1 day " : minutes >= Calendar.MINUTES_PER_DAY ? "+1 day " : "";
        return sign + (m / 60 < 10 ? "0" : "") + m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
    }

    private static String seasonNames(Calendar calendar) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < calendar.seasonCount(); i++) {
            b.append(i == 0 ? "" : ", ").append(calendar.seasonName(i));
        }
        return b.toString();
    }

    private static float number(JsonValue object, String key, float defaultValue, String path,
            List<String> problems) {
        JsonValue v = object.get(key);
        if (v == null) {
            return defaultValue;
        }
        if (!v.isNumber()) {
            problems.add(path + "." + key + ": must be a number");
            return defaultValue;
        }
        return v.asFloat();
    }

    private static void color(JsonValue object, String key, Color out, String path, List<String> problems) {
        JsonValue v = object.get(key);
        if (v == null) {
            return;
        }
        String text = v.isString() ? v.asString() : "";
        String hex = text.startsWith("#") ? text.substring(1) : text;
        boolean ok = hex.length() == 6 || hex.length() == 8;
        for (int i = 0; ok && i < hex.length(); i++) {
            ok = Character.digit(hex.charAt(i), 16) >= 0;
        }
        if (!ok) {
            problems.add(path + "." + key + ": must be a colour \"#rrggbb\" or \"#rrggbbaa\"");
            return;
        }
        out.set(Color.valueOf(hex));
    }
}
