package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** What lighting did in the last frame (F-031): read it for tuning, or on the dev tools' Lighting panel. */
@PublicApi
public final class LightingStats {

    /** Enabled lights in the world. */
    public int lights;
    /** Enabled lights that touch the view. */
    public int visible;
    /** Lights drawn into the lightmap. */
    public int drawn;
    /** Lights skipped because they miss the view. */
    public int culled;
    /** Visible lights left out because of {@link LightingSettings#maxLights}. */
    public int overBudget;
    /** Lights drawn with shadows (the sun counts as one). */
    public int shadowed;
    /** Lights that wanted shadows but were drawn without because of {@link LightingSettings#maxShadowedLights}. */
    public int shadowsOverBudget;
    /** Occluder segments tested against shadowed lights. */
    public int segmentsTested;
    /** Shadow quads and penumbra fins drawn. */
    public int shadowQuads;
    public int fins;
    /** Static occluder segments in the index. */
    public int staticSegments;
    /** Draw calls into the lightmap (and the normal buffer). */
    public int drawCalls;
    public int lightmapWidth;
    public int lightmapHeight;
    /** Time of the lighting pass, milliseconds. */
    public float buildMillis;

    void clear() {
        lights = visible = drawn = culled = overBudget = shadowed = shadowsOverBudget = 0;
        segmentsTested = shadowQuads = fins = drawCalls = 0;
    }
}
