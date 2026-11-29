package dev.ember2d.light;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * A light on an entity (F-031): a point light or a spotlight at the entity's {@code Transform} plus {@link #offset}.
 * Plain data, usable from prefabs and Tiled ({@link LightingKit}); change any field at any time.
 */
@PublicApi
public final class Light {

    public LightType type = LightType.POINT;
    public final Color color = new Color(1f, 1f, 1f, 1f);
    /** Brightness, 0..4; values above 1 matter with {@link CompositeMode#MULTIPLY_2X}. */
    public float intensity = 1f;
    /** Reach in world units: the light is 0 at this distance. */
    public float radius = 4f;
    /** Falloff exponent: 1 = soft, 2 and more = a tighter bright core. */
    public float falloff = 1f;
    /** Spotlight direction in degrees (0 right, 90 up). */
    public float angle;
    /** Spotlight half angle of full light, degrees. */
    public float innerAngle = 20f;
    /** Spotlight half angle where the light reaches 0, degrees. */
    public float outerAngle = 30f;
    /** Adds the entity's rotation to {@link #angle}. */
    public boolean followRotation;
    /** Offset from the entity's position in world units, turned with the entity's rotation. */
    public final Vector2 offset = new Vector2();
    /** Stopped by occluders whose layers match {@link #shadowLayers}. */
    public boolean castShadows = true;
    /** Size of the light source in world units: the width of the shadows' soft edges; 0 = hard shadows. */
    public float sourceRadius = 0.2f;
    /** Occluder layers that block this light, as a bit mask. */
    public int shadowLayers = 1;
    /** Higher priorities are kept first when there are more lights than a budget allows. */
    public int priority;
    /** Height above the surface for normal-mapped lighting, world units. */
    public float height = 1f;
    public boolean enabled = true;
}
