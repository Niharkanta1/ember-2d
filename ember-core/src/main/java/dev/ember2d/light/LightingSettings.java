package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** How a scene's {@link Lighting} works (F-031); read when lighting is created. */
@PublicApi
public final class LightingSettings {

    /** The largest {@link #maxLights}: one mesh holds four vertices per light with 16-bit indices. */
    public static final int MAX_LIGHTS_LIMIT = 8191;

    /**
     * The render layer where the lightmap is applied: every layer before it is lit; it and the layers after it are
     * not (glow, effects that should not be darkened). The UI is never lit.
     */
    public String compositeLayer = "lighting";
    public CompositeMode mode = CompositeMode.MULTIPLY;
    /** Lightmap resolution relative to the world image: 1, 0.5 or 0.25. */
    public float lightmapScale = 1f;
    /** At most this many lights are drawn: the highest priorities first, then the nearest to the view's centre. */
    public int maxLights = 256;
    /** At most this many lights cast shadows in a frame (same order); the others are drawn without. */
    public int maxShadowedLights = 32;
    /** Light levels quantised into this many steps for a stepped, pixel-art look; 0 = smooth. */
    public int bands;
    /** Normal-mapped lighting: sprites with a normal region are lit by the direction of each light. */
    public boolean normalMaps;
    /** Cell size of the static occluder grid, world units. */
    public float occluderGridCell = 4f;

    /** Throws if a value is out of range, naming the field. */
    public void validate() {
        if (compositeLayer == null || compositeLayer.isBlank()) {
            throw new IllegalArgumentException("LightingSettings.compositeLayer: a render layer name is required");
        }
        if (mode == null) {
            throw new IllegalArgumentException("LightingSettings.mode: required");
        }
        if (lightmapScale != 1f && lightmapScale != 0.5f && lightmapScale != 0.25f) {
            throw new IllegalArgumentException(
                    "LightingSettings.lightmapScale: 1, 0.5 or 0.25 (was " + lightmapScale + ")");
        }
        if (maxLights < 1 || maxLights > MAX_LIGHTS_LIMIT) {
            throw new IllegalArgumentException(
                    "LightingSettings.maxLights: 1.." + MAX_LIGHTS_LIMIT + " (was " + maxLights + ")");
        }
        if (maxShadowedLights < 0) {
            throw new IllegalArgumentException(
                    "LightingSettings.maxShadowedLights: >= 0 (was " + maxShadowedLights + ")");
        }
        if (bands < 0) {
            throw new IllegalArgumentException("LightingSettings.bands: >= 0 (was " + bands + ")");
        }
        if (!(occluderGridCell > 0f)) {
            throw new IllegalArgumentException(
                    "LightingSettings.occluderGridCell: > 0 (was " + occluderGridCell + ")");
        }
    }
}
