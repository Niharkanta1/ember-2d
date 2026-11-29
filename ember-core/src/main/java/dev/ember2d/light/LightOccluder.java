package dev.ember2d.light;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.PublicApi;

/**
 * Something that blocks light and casts shadows (F-031). Its shape is relative to the entity's {@code Transform}
 * (position and rotation). Plain data, usable from prefabs and Tiled ({@link LightingKit}). Occluders that never move
 * can set {@link #isStatic}: they go into the occluder grid once instead of being rebuilt every frame.
 */
@PublicApi
public final class LightOccluder {

    public OccluderShape shape = OccluderShape.BOX;
    public final Rectangle box = new Rectangle(-0.5f, -0.5f, 1f, 1f);
    /** {@code POLYGON} and {@code POLYLINE}: local points x0, y0, x1, y1, ... */
    public float[] points;
    /** {@code CIRCLE}: radius in world units. */
    public float radius = 0.5f;
    public OccluderMode mode = OccluderMode.BEHIND;
    /** The occluder's layers, as a bit mask: it blocks lights whose {@code shadowLayers} share a bit. */
    public int layers = 1;
    /** Never moves: indexed once. Changing its shape later needs {@code enabled} off and on. */
    public boolean isStatic;
    public boolean enabled = true;

    /** Runtime: the static index handle, or -1. */
    int handle = -1;
    /** Runtime: warned once about a bad shape. */
    boolean warned;
}
