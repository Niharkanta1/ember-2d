package dev.ember2d.light;

import com.badlogic.gdx.graphics.Color;
import dev.ember2d.core.PublicApi;

/**
 * A light from far away that lights everything the same (F-031): the sun or the moon. It adds its colour over the
 * whole view, and with {@link #castShadows} occluders throw shadows of {@link #shadowLength} along {@link #angle}.
 * Part of {@link LightingEnvironment}.
 */
@PublicApi
public final class DirectionalLight {

    public boolean enabled;
    public final Color color = new Color(1f, 0.95f, 0.85f, 1f);
    public float intensity = 0.6f;
    /** The direction the light travels, degrees (0 right, 90 up); shadows fall this way. */
    public float angle = 225f;
    public boolean castShadows = true;
    /** How long shadows are, world units. */
    public float shadowLength = 1f;
    /** Softness of the shadows' edges, world units at the end of the shadow. */
    public float sourceSpread = 0.1f;
    /** Occluder layers that cast sun shadows, as a bit mask. */
    public int shadowLayers = 1;
    /** Height of the sun above the surface for normal-mapped lighting (0 = grazing, 1 = straight down). */
    public float elevation = 0.6f;
    /**
     * Cloud shadows (F-039): 0 none, 1 the light fully blocked under the thickest clouds. Soft noise patches in world
     * space, {@link #cloudScale} world units across, moved by {@link #cloudOffsetX} and {@link #cloudOffsetY}.
     */
    public float cloudShadows;
    public float cloudScale = 12f;
    public float cloudOffsetX;
    public float cloudOffsetY;

    /** Copies every field of {@code other}. */
    public void set(DirectionalLight other) {
        enabled = other.enabled;
        color.set(other.color);
        intensity = other.intensity;
        angle = other.angle;
        castShadows = other.castShadows;
        shadowLength = other.shadowLength;
        sourceSpread = other.sourceSpread;
        shadowLayers = other.shadowLayers;
        elevation = other.elevation;
        cloudShadows = other.cloudShadows;
        cloudScale = other.cloudScale;
        cloudOffsetX = other.cloudOffsetX;
        cloudOffsetY = other.cloudOffsetY;
    }
}
