package dev.ember2d.editor.scene;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The scene's {@code settings.lighting} block as the editor edits it (F-060), the counterpart of the runtime's
 * {@code SceneLightingData}. Every value is optional: null means "not set" (the game's default). Colours are kept as
 * written ({@code "#rrggbb"} or {@code "#rrggbbaa"}); the editor writes {@code "#rrggbbaa"}. Values out of range are
 * kept and reported by {@link #problems()}, so a file always opens; a wrong JSON type does not open.
 */
public record SceneLightingDocument(String ambient, Float ambientIntensity, Sun sun, Boolean normalMaps,
                                    Integer bands, String mode, Float lightmapScale, String compositeLayer,
                                    Map<String, String> normalMapPairs) {

    static final Set<String> KEYS = Set.of("ambient", "ambientIntensity", "sun", "normalMaps", "bands", "mode",
            "lightmapScale", "compositeLayer", "normalMapPairs");
    static final Set<String> SUN_KEYS = Set.of("enabled", "color", "intensity", "angle", "castShadows",
            "shadowLength", "sourceSpread", "shadowLayers", "elevation");
    /** The runtime's {@code CompositeMode} names. */
    public static final List<String> MODES = List.of("MULTIPLY", "MULTIPLY_2X");

    /** A block with nothing set: the game's defaults. */
    public static final SceneLightingDocument EMPTY = new SceneLightingDocument(null, null, null, null, null, null,
            null, null, Map.of());

    /** The sun ({@code DirectionalLight}); null fields are not set. */
    public record Sun(Boolean enabled, String color, Float intensity, Float angle, Boolean castShadows,
                      Float shadowLength, Float sourceSpread, Integer shadowLayers, Float elevation) {

        public static final Sun EMPTY = new Sun(null, null, null, null, null, null, null, null, null);

        boolean isEmpty() {
            return equals(EMPTY);
        }
    }

    public SceneLightingDocument {
        normalMapPairs = Collections.unmodifiableMap(new LinkedHashMap<>(
                normalMapPairs == null ? Map.of() : normalMapPairs));
        if (sun != null && sun.isEmpty()) {
            sun = null;
        }
    }

    /** The sun, or {@link Sun#EMPTY} when it is not set. */
    public Sun sunOrEmpty() {
        return sun == null ? Sun.EMPTY : sun;
    }

    public SceneLightingDocument withAmbient(String hex) {
        return new SceneLightingDocument(hex, ambientIntensity, sun, normalMaps, bands, mode, lightmapScale,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withAmbientIntensity(Float value) {
        return new SceneLightingDocument(ambient, value, sun, normalMaps, bands, mode, lightmapScale, compositeLayer,
                normalMapPairs);
    }

    public SceneLightingDocument withSun(Sun value) {
        return new SceneLightingDocument(ambient, ambientIntensity, value, normalMaps, bands, mode, lightmapScale,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withNormalMaps(Boolean value) {
        return new SceneLightingDocument(ambient, ambientIntensity, sun, value, bands, mode, lightmapScale,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withBands(Integer value) {
        return new SceneLightingDocument(ambient, ambientIntensity, sun, normalMaps, value, mode, lightmapScale,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withMode(String value) {
        return new SceneLightingDocument(ambient, ambientIntensity, sun, normalMaps, bands, value, lightmapScale,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withLightmapScale(Float value) {
        return new SceneLightingDocument(ambient, ambientIntensity, sun, normalMaps, bands, mode, value,
                compositeLayer, normalMapPairs);
    }

    public SceneLightingDocument withCompositeLayer(String value) {
        String v = value == null || value.isBlank() ? null : value.strip();
        return new SceneLightingDocument(ambient, ambientIntensity, sun, normalMaps, bands, mode, lightmapScale, v,
                normalMapPairs);
    }

    /** Sets a pair; a null normal map removes it. A new texture is added at the end. */
    public SceneLightingDocument withNormalMapPair(String texture, String normalMap) {
        Map<String, String> pairs = new LinkedHashMap<>(normalMapPairs);
        if (normalMap == null) {
            pairs.remove(texture);
        } else {
            pairs.put(texture, normalMap);
        }
        return new SceneLightingDocument(ambient, ambientIntensity, sun, normalMaps, bands, mode, lightmapScale,
                compositeLayer, pairs);
    }

    /** The composite layer, or the runtime default {@code "lighting"}. */
    public String compositeLayerOrDefault() {
        return compositeLayer == null ? "lighting" : compositeLayer;
    }

    /** Values the runtime would refuse, as messages (empty when the block is fine). */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        color("ambient", ambient, out);
        range("ambientIntensity", ambientIntensity, 0f, 4f, out);
        if (sun != null) {
            color("sun.color", sun.color(), out);
            range("sun.intensity", sun.intensity(), 0f, 4f, out);
            range("sun.angle", sun.angle(), -360f, 720f, out);
            range("sun.shadowLength", sun.shadowLength(), 0f, 1000f, out);
            range("sun.sourceSpread", sun.sourceSpread(), 0f, 1000f, out);
            range("sun.elevation", sun.elevation(), 0f, 1f, out);
            if (sun.shadowLayers() != null && sun.shadowLayers() < 0) {
                out.add("lighting.sun.shadowLayers: must be >= 0");
            }
        }
        if (bands != null && (bands < 0 || bands > 255)) {
            out.add("lighting.bands: must be a whole number from 0 to 255");
        }
        if (mode != null && !MODES.contains(mode)) {
            out.add("lighting.mode: must be one of " + MODES);
        }
        if (lightmapScale != null && lightmapScale != 1f && lightmapScale != 0.5f && lightmapScale != 0.25f) {
            out.add("lighting.lightmapScale: must be 1, 0.5 or 0.25");
        }
        return out;
    }

    private static void color(String key, String hex, List<String> out) {
        if (hex != null && parseColor(hex) == null) {
            out.add("lighting." + key + ": must be a colour \"#rrggbb\" or \"#rrggbbaa\"");
        }
    }

    private static void range(String key, Float v, float min, float max, List<String> out) {
        if (v != null && !(v >= min && v <= max)) {
            out.add("lighting." + key + ": must be from " + JsonNumbers.text(min) + " to " + JsonNumbers.text(max));
        }
    }

    /** RGBA 0..1 from {@code "#rrggbb"} or {@code "#rrggbbaa"}, or null if it is not a colour. */
    public static float[] parseColor(String hex) {
        if (hex == null) {
            return null;
        }
        String h = hex.startsWith("#") ? hex.substring(1) : hex;
        if (!h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
            return null;
        }
        float[] c = new float[4];
        for (int i = 0; i < 4; i++) {
            c[i] = i * 2 < h.length() ? Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16) / 255f : 1f;
        }
        return c;
    }

    /** {@code "#rrggbbaa"} from RGBA 0..1. */
    public static String hex(float r, float g, float b, float a) {
        return String.format(Locale.ROOT, "#%02x%02x%02x%02x", channel(r), channel(g), channel(b), channel(a));
    }

    private static int channel(float v) {
        return Math.round(Math.max(0f, Math.min(1f, v)) * 255f);
    }

    // ---- JSON ----

    /** Reads a block; throws on unknown keys or wrong JSON types (as the rest of the scene file). */
    static SceneLightingDocument read(JsonValue block) {
        if (!block.isObject()) {
            throw new IllegalArgumentException("settings.lighting must be an object");
        }
        unknown(block, KEYS, "settings.lighting");
        Sun sun = null;
        JsonValue s = block.get("sun");
        if (s != null && !s.isNull()) {
            if (!s.isObject()) {
                throw new IllegalArgumentException("settings.lighting.sun must be an object");
            }
            unknown(s, SUN_KEYS, "settings.lighting.sun");
            sun = new Sun(bool(s, "enabled"), string(s, "color"), number(s, "intensity"), number(s, "angle"),
                    bool(s, "castShadows"), number(s, "shadowLength"), number(s, "sourceSpread"),
                    integer(s, "shadowLayers"), number(s, "elevation"));
        }
        Map<String, String> pairs = new LinkedHashMap<>();
        JsonValue p = block.get("normalMapPairs");
        if (p != null && !p.isNull()) {
            if (!p.isObject()) {
                throw new IllegalArgumentException("settings.lighting.normalMapPairs must be an object");
            }
            for (JsonValue pair = p.child; pair != null; pair = pair.next) {
                if (!pair.isString()) {
                    throw new IllegalArgumentException("settings.lighting.normalMapPairs." + pair.name
                            + " must be a texture ID");
                }
                pairs.put(pair.name, pair.asString());
            }
        }
        return new SceneLightingDocument(string(block, "ambient"), number(block, "ambientIntensity"), sun,
                bool(block, "normalMaps"), integer(block, "bands"), string(block, "mode"),
                number(block, "lightmapScale"), string(block, "compositeLayer"), pairs);
    }

    /** The block as JSON text, as the scene file holds it. */
    public String toJsonText() {
        return toJson().toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json);
    }

    /** The block in the key order of the spec; only the set values. */
    JsonValue toJson() {
        JsonValue o = new JsonValue(JsonValue.ValueType.object);
        put(o, "ambient", ambient);
        put(o, "ambientIntensity", ambientIntensity);
        if (sun != null) {
            JsonValue s = new JsonValue(JsonValue.ValueType.object);
            put(s, "enabled", sun.enabled());
            put(s, "color", sun.color());
            put(s, "intensity", sun.intensity());
            put(s, "angle", sun.angle());
            put(s, "castShadows", sun.castShadows());
            put(s, "shadowLength", sun.shadowLength());
            put(s, "sourceSpread", sun.sourceSpread());
            put(s, "shadowLayers", sun.shadowLayers());
            put(s, "elevation", sun.elevation());
            o.addChild("sun", s);
        }
        put(o, "normalMaps", normalMaps);
        put(o, "bands", bands);
        put(o, "mode", mode);
        put(o, "lightmapScale", lightmapScale);
        put(o, "compositeLayer", compositeLayer);
        if (!normalMapPairs.isEmpty()) {
            JsonValue pairs = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, String> e : normalMapPairs.entrySet()) {
                pairs.addChild(e.getKey(), new JsonValue(e.getValue()));
            }
            o.addChild("normalMapPairs", pairs);
        }
        return o;
    }

    private static void put(JsonValue o, String key, Object v) {
        if (v instanceof String s) {
            o.addChild(key, new JsonValue(s));
        } else if (v instanceof Boolean b) {
            o.addChild(key, new JsonValue(b));
        } else if (v instanceof Integer i) {
            o.addChild(key, new JsonValue((long) i));
        } else if (v instanceof Float f) {
            o.addChild(key, JsonNumbers.value(f));
        }
    }

    private static void unknown(JsonValue o, Set<String> keys, String where) {
        for (JsonValue k = o.child; k != null; k = k.next) {
            if (!keys.contains(k.name)) {
                throw new IllegalArgumentException("Unsupported " + where + " field '" + k.name + "'");
            }
        }
    }

    private static String string(JsonValue o, String key) {
        JsonValue v = o.get(key);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isString()) {
            throw new IllegalArgumentException(key + " must be a string");
        }
        return v.asString();
    }

    private static Float number(JsonValue o, String key) {
        JsonValue v = o.get(key);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isNumber()) {
            throw new IllegalArgumentException(key + " must be a number");
        }
        return v.asFloat();
    }

    private static Integer integer(JsonValue o, String key) {
        JsonValue v = o.get(key);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isNumber() || v.asDouble() != Math.rint(v.asDouble())) {
            throw new IllegalArgumentException(key + " must be a whole number");
        }
        return (int) v.asLong();
    }

    private static Boolean bool(JsonValue o, String key) {
        JsonValue v = o.get(key);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isBoolean()) {
            throw new IllegalArgumentException(key + " must be true or false");
        }
        return v.asBoolean();
    }
}
