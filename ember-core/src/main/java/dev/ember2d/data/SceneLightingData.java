package dev.ember2d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The validated {@code settings.lighting} block of a scene file (F-060): the scene's ambient light, sun and lighting
 * settings, and texture to normal map pairs. Every value is optional; null means "not set, keep the default". Plain
 * values only: {@code ember.light.SceneLighting} turns them into {@code LightingSettings} and applies them to a
 * {@code Lighting}. Read with {@link SceneSettings#lighting()}.
 *
 * <pre>{@code
 * "lighting": {
 *   "ambient": "#4a4670ff", "ambientIntensity": 1,
 *   "sun": { "enabled": false, "color": "#fff2d9ff", "intensity": 0.6, "angle": 225,
 *            "castShadows": true, "shadowLength": 1, "elevation": 0.6 },
 *   "normalMaps": true, "bands": 0, "mode": "MULTIPLY", "lightmapScale": 1, "compositeLayer": "lighting",
 *   "normalMapPairs": { "tex.bricks": "tex.bricks_n" }
 * }
 * }</pre>
 */
@PublicApi
public final class SceneLightingData {

    /** The keys of the block. */
    public static final Set<String> KEYS = Set.of("ambient", "ambientIntensity", "sun", "normalMaps", "bands", "mode",
            "lightmapScale", "compositeLayer", "normalMapPairs");
    /** The keys of {@code sun}. */
    public static final Set<String> SUN_KEYS = Set.of("enabled", "color", "intensity", "angle", "castShadows",
            "shadowLength", "sourceSpread", "shadowLayers", "elevation");
    /** The names {@code mode} accepts: the constants of {@code ember.light.CompositeMode}. */
    public static final Set<String> MODES = Set.of("MULTIPLY", "MULTIPLY_2X");

    private final Color ambient;
    private final Float ambientIntensity;
    private final Boolean sunEnabled;
    private final Color sunColor;
    private final Float sunIntensity;
    private final Float sunAngle;
    private final Boolean sunCastShadows;
    private final Float sunShadowLength;
    private final Float sunSourceSpread;
    private final Integer sunShadowLayers;
    private final Float sunElevation;
    private final Boolean normalMaps;
    private final Integer bands;
    private final String mode;
    private final Float lightmapScale;
    private final String compositeLayer;
    private final Map<String, String> normalMapPairs;

    private SceneLightingData(Builder b) {
        ambient = b.ambient;
        ambientIntensity = b.ambientIntensity;
        sunEnabled = b.sunEnabled;
        sunColor = b.sunColor;
        sunIntensity = b.sunIntensity;
        sunAngle = b.sunAngle;
        sunCastShadows = b.sunCastShadows;
        sunShadowLength = b.sunShadowLength;
        sunSourceSpread = b.sunSourceSpread;
        sunShadowLayers = b.sunShadowLayers;
        sunElevation = b.sunElevation;
        normalMaps = b.normalMaps;
        bands = b.bands;
        mode = b.mode;
        lightmapScale = b.lightmapScale;
        compositeLayer = b.compositeLayer;
        normalMapPairs = Collections.unmodifiableMap(new LinkedHashMap<>(b.normalMapPairs));
    }

    /** The ambient colour (a copy), or null. */
    public Color ambient() {
        return ambient == null ? null : new Color(ambient);
    }

    public Float ambientIntensity() {
        return ambientIntensity;
    }

    public Boolean sunEnabled() {
        return sunEnabled;
    }

    /** The sun's colour (a copy), or null. */
    public Color sunColor() {
        return sunColor == null ? null : new Color(sunColor);
    }

    public Float sunIntensity() {
        return sunIntensity;
    }

    /** Degrees, the direction the sunlight travels (0 right, 90 up). */
    public Float sunAngle() {
        return sunAngle;
    }

    public Boolean sunCastShadows() {
        return sunCastShadows;
    }

    public Float sunShadowLength() {
        return sunShadowLength;
    }

    public Float sunSourceSpread() {
        return sunSourceSpread;
    }

    public Integer sunShadowLayers() {
        return sunShadowLayers;
    }

    public Float sunElevation() {
        return sunElevation;
    }

    public Boolean normalMaps() {
        return normalMaps;
    }

    public Integer bands() {
        return bands;
    }

    /** One of {@link #MODES}, or null. */
    public String mode() {
        return mode;
    }

    /** 1, 0.5 or 0.25, or null. */
    public Float lightmapScale() {
        return lightmapScale;
    }

    public String compositeLayer() {
        return compositeLayer;
    }

    /** Texture asset ID to normal map asset ID, in file order (never null). */
    public Map<String, String> normalMapPairs() {
        return normalMapPairs;
    }

    @Override
    public String toString() {
        return "SceneLightingData[ambient=" + ambient + ", mode=" + mode + ", compositeLayer=" + compositeLayer
                + ", normalMaps=" + normalMaps + ", pairs=" + normalMapPairs.size() + "]";
    }

    /**
     * Reads and checks a {@code lighting} block, adding a problem for every bad key or value (those values stay
     * unset). Normal map pairs must name textures in the manifest when {@code assets} is not null.
     */
    static SceneLightingData parse(String where, JsonValue block, Assets assets, List<String> problems) {
        Builder b = new Builder();
        if (!block.isObject()) {
            problems.add(where + ": must be an object with " + sorted(KEYS));
            return new SceneLightingData(b);
        }
        unknown(where, block, KEYS, problems);
        b.ambient = color(where + ".ambient", block.get("ambient"), problems);
        b.ambientIntensity = number(where + ".ambientIntensity", block.get("ambientIntensity"), 0f, 4f, problems);
        JsonValue sun = block.get("sun");
        if (sun != null && !sun.isNull()) {
            String s = where + ".sun";
            if (!sun.isObject()) {
                problems.add(s + ": must be an object with " + sorted(SUN_KEYS));
            } else {
                unknown(s, sun, SUN_KEYS, problems);
                b.sunEnabled = bool(s + ".enabled", sun.get("enabled"), problems);
                b.sunColor = color(s + ".color", sun.get("color"), problems);
                b.sunIntensity = number(s + ".intensity", sun.get("intensity"), 0f, 4f, problems);
                b.sunAngle = number(s + ".angle", sun.get("angle"), -360f, 720f, problems);
                b.sunCastShadows = bool(s + ".castShadows", sun.get("castShadows"), problems);
                b.sunShadowLength = number(s + ".shadowLength", sun.get("shadowLength"), 0f, 1000f, problems);
                b.sunSourceSpread = number(s + ".sourceSpread", sun.get("sourceSpread"), 0f, 1000f, problems);
                b.sunShadowLayers = integer(s + ".shadowLayers", sun.get("shadowLayers"), 0, Integer.MAX_VALUE,
                        problems);
                b.sunElevation = number(s + ".elevation", sun.get("elevation"), 0f, 1f, problems);
            }
        }
        b.normalMaps = bool(where + ".normalMaps", block.get("normalMaps"), problems);
        b.bands = integer(where + ".bands", block.get("bands"), 0, 255, problems);
        JsonValue mode = block.get("mode");
        if (mode != null && !mode.isNull()) {
            if (mode.isString() && MODES.contains(mode.asString())) {
                b.mode = mode.asString();
            } else {
                problems.add(where + ".mode: must be one of " + sorted(MODES));
            }
        }
        Float scale = number(where + ".lightmapScale", block.get("lightmapScale"), 0f, 1f, problems);
        if (scale != null && scale != 1f && scale != 0.5f && scale != 0.25f) {
            problems.add(where + ".lightmapScale: must be 1, 0.5 or 0.25");
        } else {
            b.lightmapScale = scale;
        }
        JsonValue layer = block.get("compositeLayer");
        if (layer != null && !layer.isNull()) {
            if (layer.isString() && !layer.asString().isBlank()) {
                b.compositeLayer = layer.asString();
            } else {
                problems.add(where + ".compositeLayer: must be a render layer name");
            }
        }
        JsonValue pairs = block.get("normalMapPairs");
        if (pairs != null && !pairs.isNull()) {
            String p = where + ".normalMapPairs";
            if (!pairs.isObject()) {
                problems.add(p + ": must be an object of texture ID to normal map ID");
            } else {
                for (JsonValue pair = pairs.child; pair != null; pair = pair.next) {
                    if (!pair.isString() || pair.asString().isBlank()) {
                        problems.add(p + "." + pair.name + ": must be a normal map texture ID");
                    } else if (assets != null && !assets.contains(pair.name)) {
                        problems.add(p + ": unknown texture \"" + pair.name + "\" (not in the asset manifest)");
                    } else if (assets != null && !assets.contains(pair.asString())) {
                        problems.add(p + "." + pair.name + ": unknown texture \"" + pair.asString()
                                + "\" (not in the asset manifest)");
                    } else {
                        b.normalMapPairs.put(pair.name, pair.asString());
                    }
                }
            }
        }
        return new SceneLightingData(b);
    }

    private static void unknown(String where, JsonValue object, Set<String> allowed, List<String> problems) {
        for (JsonValue key = object.child; key != null; key = key.next) {
            if (!allowed.contains(key.name)) {
                problems.add(where + ": unknown field \"" + key.name + "\" (expected " + sorted(allowed) + ")");
            }
        }
    }

    private static List<String> sorted(Set<String> keys) {
        return keys.stream().sorted().toList();
    }

    private static Color color(String where, JsonValue v, List<String> problems) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isString()) {
            String h = v.asString().startsWith("#") ? v.asString().substring(1) : v.asString();
            if (h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
                return Color.valueOf(h);
            }
        }
        problems.add(where + ": must be a colour \"#rrggbb\" or \"#rrggbbaa\"");
        return null;
    }

    private static Float number(String where, JsonValue v, float min, float max, List<String> problems) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isNumber() && v.asFloat() >= min && v.asFloat() <= max) {
            return v.asFloat();
        }
        problems.add(where + ": must be a number from " + trim(min) + " to " + trim(max));
        return null;
    }

    private static Integer integer(String where, JsonValue v, int min, int max, List<String> problems) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isNumber() && v.asDouble() == Math.rint(v.asDouble()) && v.asLong() >= min && v.asLong() <= max) {
            return (int) v.asLong();
        }
        problems.add(where + ": must be a whole number from " + min + (max == Integer.MAX_VALUE ? " up" : " to " + max));
        return null;
    }

    private static Boolean bool(String where, JsonValue v, List<String> problems) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (v.isBoolean()) {
            return v.asBoolean();
        }
        problems.add(where + ": must be true or false");
        return null;
    }

    private static String trim(float f) {
        return f == (long) f ? Long.toString((long) f) : Float.toString(f);
    }

    private static final class Builder {
        Color ambient;
        Float ambientIntensity;
        Boolean sunEnabled;
        Color sunColor;
        Float sunIntensity;
        Float sunAngle;
        Boolean sunCastShadows;
        Float sunShadowLength;
        Float sunSourceSpread;
        Integer sunShadowLayers;
        Float sunElevation;
        Boolean normalMaps;
        Integer bands;
        String mode;
        Float lightmapScale;
        String compositeLayer;
        final Map<String, String> normalMapPairs = new LinkedHashMap<>();
    }
}
