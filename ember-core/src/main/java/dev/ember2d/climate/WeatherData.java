package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code weather.json} parsed (F-039, I-1120): the weather types (built-in ones plus the file's), the forecast
 * tables per season, and the change and wetness settings.
 *
 * <pre>
 * {"version": 1,
 *  "types": {"rain": {"sound": "sfx.rain_loop"},
 *            "sandstorm": {"inherits": "windy", "fog": {"color": "#c8a060", "density": 0.7}}},
 *  "seasons": {"spring": {"chances": {"clear": 0.5, "cloudy": 0.2, "rain": 0.25, "storm": 0.05},
 *                         "after": {"rain": {"rain": 0.4}}}},
 *  "transitionMinutes": 20, "changeHours": [6, 13],
 *  "wetness": {"wetPerHour": 2.0, "dryPerHour": 0.15},
 *  "effects": {"rain": "weather/drop", "snow": "weather/flake", "hail": "weather/hail", "splash": "weather/splash",
 *              "bolt": "weather/bolt"}}
 * </pre>
 *
 * A type in the file with a built-in name changes only the fields it gives. {@code after} sets the chances of the
 * listed types after the given weather; the other types share what is left in proportion to their chances.
 * {@code effects} names the regions the precipitation layer draws (one atlas, so one draw call; any can be left out).
 * A season
 * without tables is always clear. Chances that do not add up to 1 are scaled to 1 with a warning.
 */
final class WeatherData {

    /** The built-in types; games add their own and override fields of these. */
    static final String BUILT_IN = """
            {"clear": {},
             "cloudy": {"sky": {"ambient": 0.85, "sun": 0.5, "saturation": 0.9}, "wind": {"strength": 0.15, "gusts": 0.2},
                        "clouds": {"shadows": 0.45, "scale": 14}},
             "rain": {"sky": {"ambient": 0.7, "sun": 0.3, "saturation": 0.85, "contrast": 0.95},
                      "precipitation": {"kind": "rain", "density": 0.6, "angle": 12, "speed": 22, "size": 0.6},
                      "wind": {"strength": 0.35, "gusts": 0.3}, "wetness": 1.0},
             "storm": {"inherits": "rain", "sky": {"ambient": 0.55, "sun": 0.15, "exposure": 0.9},
                       "precipitation": {"density": 1.0, "angle": 25, "speed": 28},
                       "wind": {"strength": 0.7, "gusts": 0.5},
                       "lightning": {"perMinute": 4, "flash": 0.9, "thunderDelay": [0.5, 3.0]}},
             "snow": {"sky": {"ambient": 0.9, "sun": 0.5, "saturation": 0.8},
                      "precipitation": {"kind": "snow", "density": 0.5, "angle": 5, "speed": 3, "size": 0.25},
                      "wind": {"strength": 0.15, "gusts": 0.2}, "wetness": 0.3},
             "fog": {"sky": {"ambient": 0.85, "sun": 0.4, "saturation": 0.85, "contrast": 0.8},
                     "fog": {"color": "#c8ccd4", "density": 0.6, "height": 1.0}, "wind": {"strength": 0.05, "gusts": 0.1}},
             "windy": {"sky": {"sun": 0.9}, "wind": {"strength": 0.8, "gusts": 0.6},
                       "clouds": {"shadows": 0.25, "scale": 18}}}
            """;

    final WeatherType[] types;
    /** Cumulative distributions: [season][previous type + 1][type]; previous -1 means none. */
    final float[][][] cumulative;
    final int[] changeHours;
    final float transitionMinutes;
    final float wetPerHour;
    final float dryPerHour;
    final List<String> warnings;
    /** Region IDs by precipitation kind ordinal (none unused), or null. */
    final String[] fallRegions = new String[Precipitation.values().length];
    String splashRegion;
    String boltRegion;

    private WeatherData(WeatherType[] types, float[][][] cumulative, int[] changeHours, float transitionMinutes,
            float wetPerHour, float dryPerHour, List<String> warnings) {
        this.types = types;
        this.cumulative = cumulative;
        this.changeHours = changeHours;
        this.transitionMinutes = transitionMinutes;
        this.wetPerHour = wetPerHour;
        this.dryPerHour = dryPerHour;
        this.warnings = warnings;
    }

    int index(String name) {
        for (int i = 0; i < types.length; i++) {
            if (types[i].name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Parses and validates.
     *
     * @param assets checks sound IDs, or null to skip that check
     * @throws ClimateDataException listing every problem with its JSON path
     */
    static WeatherData parse(JsonValue json, String file, Calendar calendar, Assets assets) {
        if (json == null || !json.isObject()) {
            throw new ClimateDataException(file, List.of("the file must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }

        // Layers per type name: the file's block first, then the built-in one.
        Map<String, List<JsonValue>> own = new LinkedHashMap<>();
        for (JsonValue t = new JsonReader().parse(BUILT_IN).child; t != null; t = t.next) {
            own.computeIfAbsent(t.name, k -> new ArrayList<>()).add(t);
        }
        JsonValue typesJson = json.get("types");
        if (typesJson != null) {
            if (!typesJson.isObject()) {
                problems.add("types: must be an object of type name to settings");
            } else {
                for (JsonValue t = typesJson.child; t != null; t = t.next) {
                    if (!t.isObject()) {
                        problems.add("types." + t.name + ": must be an object");
                        continue;
                    }
                    own.computeIfAbsent(t.name, k -> new ArrayList<>()).add(0, t);
                }
            }
        }
        List<String> names = new ArrayList<>(own.keySet());
        WeatherType[] types = new WeatherType[names.size()];
        for (int i = 0; i < types.length; i++) {
            List<JsonValue> layers = new ArrayList<>();
            String name = names.get(i);
            List<String> chain = new ArrayList<>();
            String at = name;
            while (at != null) {
                if (chain.contains(at)) {
                    problems.add("types." + name + ".inherits: inherits from itself through " + String.join(" -> ",
                            chain) + " -> " + at);
                    break;
                }
                chain.add(at);
                List<JsonValue> mine = own.get(at);
                if (mine == null) {
                    problems.add("types." + chain.get(chain.size() - 2) + ".inherits: unknown type \"" + at + "\"");
                    break;
                }
                layers.addAll(mine);
                String parent = null;
                for (JsonValue layer : mine) {
                    JsonValue p = layer.get("inherits");
                    if (p != null) {
                        parent = p.isString() ? p.asString() : null;
                        if (parent == null) {
                            problems.add("types." + at + ".inherits: must be a type name");
                        }
                        break;
                    }
                }
                at = parent;
            }
            types[i] = type(name, layers, assets, problems);
        }

        int[] changeHours = {6};
        JsonValue hours = json.get("changeHours");
        if (hours != null) {
            if (!hours.isArray() || hours.size == 0) {
                problems.add("changeHours: must be a non-empty array of hours 0 to 23");
            } else {
                changeHours = new int[hours.size];
                int k = 0;
                for (JsonValue h = hours.child; h != null; h = h.next, k++) {
                    int v = h.isNumber() ? h.asInt() : -1;
                    if (v < 0 || v > 23 || (k > 0 && v <= changeHours[k - 1])) {
                        problems.add("changeHours[" + k + "]: must be an hour 0 to 23, after the one before");
                    }
                    changeHours[k] = v;
                }
            }
        }
        float transition = number(json, "transitionMinutes", 20f, "", problems);
        if (transition < 0f) {
            problems.add("transitionMinutes: must be >= 0");
        }
        float wet = 2f;
        float dry = 0.15f;
        JsonValue wetness = json.get("wetness");
        if (wetness != null) {
            wet = number(wetness, "wetPerHour", wet, "wetness.", problems);
            dry = number(wetness, "dryPerHour", dry, "wetness.", problems);
            if (wet < 0f || dry < 0f) {
                problems.add("wetness: rates must be >= 0");
            }
        }

        float[][][] cumulative = new float[calendar.seasonCount()][types.length + 1][];
        JsonValue seasons = json.get("seasons");
        boolean[] seen = new boolean[calendar.seasonCount()];
        if (seasons != null && !seasons.isObject()) {
            problems.add("seasons: must be an object of season name to {\"chances\": ..., \"after\": ...}");
            seasons = null;
        }
        for (JsonValue s = seasons == null ? null : seasons.child; s != null; s = s.next) {
            String path = "seasons." + s.name;
            int season = calendar.seasonIndex(s.name);
            if (season < 0) {
                problems.add(path + ": unknown season");
                continue;
            }
            seen[season] = true;
            float[] chances = chances(s.get("chances"), path + ".chances", names, problems, warnings, true);
            cumulative[season][0] = cumulate(chances);
            float[][] after = new float[types.length][];
            JsonValue afterJson = s.get("after");
            if (afterJson != null) {
                for (JsonValue prev = afterJson.child; prev != null; prev = prev.next) {
                    int p = names.indexOf(prev.name);
                    if (p < 0) {
                        problems.add(path + ".after." + prev.name + ": unknown weather type");
                        continue;
                    }
                    after[p] = chances(prev, path + ".after." + prev.name, names, problems, warnings, false);
                }
            }
            for (int p = 0; p < types.length; p++) {
                cumulative[season][p + 1] = after[p] == null ? cumulative[season][0]
                        : cumulate(override(chances, after[p], path + ".after." + names.get(p), problems));
            }
        }
        float[] alwaysClear = new float[types.length];
        alwaysClear[names.indexOf("clear")] = 1f;
        float[] clear = cumulate(alwaysClear);
        for (int season = 0; season < seen.length; season++) {
            if (!seen[season]) {
                warnings.add("seasons." + calendar.seasonName(season) + ": no forecast table; always clear");
                for (int p = 0; p <= types.length; p++) {
                    cumulative[season][p] = clear;
                }
            }
        }

        for (int i = 0; i < calendar.specialCount(); i++) {
            String w = calendar.specialWeather(i);
            if (w != null && !names.contains(w)) {
                problems.add("special day \"" + calendar.specialId(i) + "\" in the calendar fixes the weather to "
                        + "unknown type \"" + w + "\"");
            }
        }
        String[] effects = new String[5];   // rain, snow, hail, splash, bolt
        List<String> effectKeys = List.of("rain", "snow", "hail", "splash", "bolt");
        JsonValue effectsJson = json.get("effects");
        if (effectsJson != null) {
            if (!effectsJson.isObject()) {
                problems.add("effects: must be an object of effect to region ID");
            } else {
                for (JsonValue e = effectsJson.child; e != null; e = e.next) {
                    int k = effectKeys.indexOf(e.name);
                    if (k < 0) {
                        problems.add("effects." + e.name + ": unknown effect (rain, snow, hail, splash or bolt)");
                    } else if (!e.isString() || e.asString().isBlank()) {
                        problems.add("effects." + e.name + ": must be a region ID");
                    } else {
                        effects[k] = e.asString();
                        int slash = effects[k].indexOf('/');
                        String asset = slash < 0 ? effects[k] : effects[k].substring(0, slash);
                        if (assets != null && !assets.contains(asset)) {
                            problems.add("effects." + e.name + ": unknown texture or atlas \"" + asset
                                    + "\" (not in the asset manifest)");
                        }
                    }
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ClimateDataException(file, problems);
        }
        WeatherData data = new WeatherData(types, cumulative, changeHours, transition, wet, dry, List.copyOf(warnings));
        data.fallRegions[Precipitation.RAIN.ordinal()] = effects[0];
        data.fallRegions[Precipitation.SNOW.ordinal()] = effects[1];
        data.fallRegions[Precipitation.HAIL.ordinal()] = effects[2];
        data.splashRegion = effects[3];
        data.boltRegion = effects[4];
        return data;
    }

    private static WeatherType type(String name, List<JsonValue> layers, Assets assets, List<String> problems) {
        String p = "types." + name;
        float[] sky = {
            num(layers, "sky", "ambient", 1f, p, problems), num(layers, "sky", "sun", 1f, p, problems),
            num(layers, "sky", "exposure", 1f, p, problems), num(layers, "sky", "saturation", 1f, p, problems),
            num(layers, "sky", "contrast", 1f, p, problems)};
        String kindName = str(layers, "precipitation", "kind", "none", p, problems);
        Precipitation kind = Precipitation.parse(kindName);
        if (kind == null) {
            problems.add(p + ".precipitation.kind: must be none, rain, snow or hail (was \"" + kindName + "\")");
            kind = Precipitation.NONE;
        }
        float[] fall = {
            num(layers, "precipitation", "density", 0f, p, problems),
            num(layers, "precipitation", "angle", 0f, p, problems),
            num(layers, "precipitation", "speed", 10f, p, problems),
            num(layers, "precipitation", "size", 1f, p, problems)};
        Color fogColor = new Color(0.8f, 0.8f, 0.82f, 1f);
        JsonValue c = find(layers, "fog", "color");
        if (c != null) {
            String hex = c.isString() ? c.asString().replace("#", "") : "";
            boolean ok = hex.length() == 6 || hex.length() == 8;
            for (int i = 0; ok && i < hex.length(); i++) {
                ok = Character.digit(hex.charAt(i), 16) >= 0;
            }
            if (ok) {
                fogColor.set(Color.valueOf(hex));
            } else {
                problems.add(p + ".fog.color: must be a colour \"#rrggbb\"");
            }
        }
        float[] fog = {num(layers, "fog", "density", 0f, p, problems), num(layers, "fog", "height", 1f, p, problems)};
        float[] wind = {
            num(layers, "wind", "strength", 0f, p, problems), num(layers, "wind", "gusts", 0f, p, problems),
            num(layers, "wind", "direction", Float.NaN, p, problems)};
        float[] lightning = {
            num(layers, "lightning", "perMinute", 0f, p, problems), num(layers, "lightning", "flash", 0.8f, p, problems),
            0.5f, 3f};
        JsonValue delay = find(layers, "lightning", "thunderDelay");
        if (delay != null) {
            if (delay.isArray() && delay.size == 2 && delay.child.isNumber() && delay.child.next.isNumber()
                    && delay.child.asFloat() >= 0f && delay.child.next.asFloat() >= delay.child.asFloat()) {
                lightning[2] = delay.child.asFloat();
                lightning[3] = delay.child.next.asFloat();
            } else {
                problems.add(p + ".lightning.thunderDelay: must be [min, max] seconds, 0 <= min <= max");
            }
        }
        String thunder = str(layers, "lightning", "thunderSound", null, p, problems);
        float[] clouds = {num(layers, "clouds", "shadows", 0f, p, problems),
            num(layers, "clouds", "scale", 12f, p, problems)};
        if (clouds[0] < 0f || clouds[0] > 1f || clouds[1] <= 0f) {
            problems.add(p + ".clouds: shadows must be 0 to 1 and scale > 0");
        }
        float wetness = num(layers, null, "wetness", 0f, p, problems);
        String sound = str(layers, null, "sound", null, p, problems);
        for (float v : new float[] {fall[0], fog[0], wind[0], wind[1], lightning[1], wetness}) {
            if (v < 0f || v > 1f) {
                problems.add(p + ": densities, wind, flash and wetness must be 0 to 1");
                break;
            }
        }
        for (float v : sky) {
            if (v < 0f) {
                problems.add(p + ".sky: multipliers must be >= 0");
                break;
            }
        }
        if (lightning[0] < 0f) {
            problems.add(p + ".lightning.perMinute: must be >= 0");
        }
        if (assets != null) {
            if (sound != null && !assets.contains(sound)) {
                problems.add(p + ".sound: unknown sound \"" + sound + "\" (not in the asset manifest)");
            }
            if (thunder != null && !assets.contains(thunder)) {
                problems.add(p + ".lightning.thunderSound: unknown sound \"" + thunder + "\" (not in the asset manifest)");
            }
        }
        return new WeatherType(name, sky, kind, fall, fogColor, fog, wind, lightning, thunder, clouds, wetness, sound);
    }

    /** The value of block.key (or key at the top with a null block) in the first layer that has it. */
    private static JsonValue find(List<JsonValue> layers, String block, String key) {
        for (JsonValue layer : layers) {
            JsonValue holder = block == null ? layer : layer.get(block);
            if (holder != null && holder.isObject() && holder.has(key)) {
                return holder.get(key);
            }
        }
        return null;
    }

    private static float num(List<JsonValue> layers, String block, String key, float defaultValue, String path,
            List<String> problems) {
        JsonValue v = find(layers, block, key);
        if (v == null) {
            return defaultValue;
        }
        if (!v.isNumber()) {
            problems.add(path + "." + (block == null ? "" : block + ".") + key + ": must be a number");
            return defaultValue;
        }
        return v.asFloat();
    }

    private static String str(List<JsonValue> layers, String block, String key, String defaultValue, String path,
            List<String> problems) {
        JsonValue v = find(layers, block, key);
        if (v == null) {
            return defaultValue;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problems.add(path + "." + (block == null ? "" : block + ".") + key + ": must be a non-empty string");
            return defaultValue;
        }
        return v.asString();
    }

    private static float number(JsonValue object, String key, float defaultValue, String prefix,
            List<String> problems) {
        JsonValue v = object.get(key);
        if (v == null) {
            return defaultValue;
        }
        if (!v.isNumber()) {
            problems.add(prefix + key + ": must be a number");
            return defaultValue;
        }
        return v.asFloat();
    }

    /** Chances by type index; NaN where not given (for "after"). Whole tables are scaled to 1 with a warning. */
    private static float[] chances(JsonValue json, String path, List<String> names, List<String> problems,
            List<String> warnings, boolean whole) {
        float[] out = new float[names.size()];
        if (!whole) {
            java.util.Arrays.fill(out, Float.NaN);
        }
        if (json == null || !json.isObject() || json.child == null) {
            problems.add(path + ": must be an object of weather type to chance");
            return out;
        }
        float sum = 0f;
        for (JsonValue c = json.child; c != null; c = c.next) {
            int t = names.indexOf(c.name);
            if (t < 0) {
                problems.add(path + "." + c.name + ": unknown weather type");
                continue;
            }
            if (!c.isNumber() || c.asFloat() < 0f) {
                problems.add(path + "." + c.name + ": must be a number >= 0");
                continue;
            }
            out[t] = c.asFloat();
            sum += c.asFloat();
        }
        if (whole) {
            if (sum <= 0f) {
                problems.add(path + ": the chances add up to 0");
            } else if (Math.abs(sum - 1f) > 1e-3f) {
                warnings.add(path + ": the chances add up to " + sum + ", not 1; scaled to 1");
                for (int i = 0; i < out.length; i++) {
                    out[i] /= sum;
                }
            }
        } else if (sum > 1f + 1e-3f) {
            problems.add(path + ": the chances add up to " + sum + ", more than 1");
        }
        return out;
    }

    /** The season's chances with the "after" ones set and the others scaled into what is left. */
    private static float[] override(float[] chances, float[] after, String path, List<String> problems) {
        float fixed = 0f;
        float others = 0f;
        for (int i = 0; i < chances.length; i++) {
            if (Float.isNaN(after[i])) {
                others += chances[i];
            } else {
                fixed += after[i];
            }
        }
        float left = Math.max(0f, 1f - fixed);
        float[] out = new float[chances.length];
        for (int i = 0; i < chances.length; i++) {
            if (!Float.isNaN(after[i])) {
                out[i] = after[i];
            } else if (others > 0f) {
                out[i] = chances[i] / others * left;
            }
        }
        if (others <= 0f && fixed <= 0f) {
            problems.add(path + ": leaves no weather with a chance");
        }
        return out;
    }

    private static float[] cumulate(float[] chances) {
        float[] out = new float[chances.length];
        float sum = 0f;
        for (int i = 0; i < chances.length; i++) {
            sum += chances[i];
            out[i] = sum;
        }
        return out;
    }

    /** Picks a type for a uniform value in [0, 1) from a cumulative table. */
    static int pick(float[] cumulative, double r) {
        double scaled = r * cumulative[cumulative.length - 1];
        for (int i = 0; i < cumulative.length; i++) {
            if (scaled < cumulative[i]) {
                return i;
            }
        }
        for (int i = cumulative.length - 1; i >= 0; i--) {   // rounding: the last type with a chance
            if (i == 0 || cumulative[i] > cumulative[i - 1]) {
                return i;
            }
        }
        return 0;
    }
}
