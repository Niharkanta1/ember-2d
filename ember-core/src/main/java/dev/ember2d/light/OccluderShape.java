package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** The shape of a {@link LightOccluder} (F-031). */
@PublicApi
public enum OccluderShape {
    /** {@code box}, relative to the entity's position. */
    BOX,
    /** {@code points} as a closed outline (any winding). */
    POLYGON,
    /** {@code points} as an open line: a thin wall or fence; it casts from both sides. */
    POLYLINE,
    /** {@code radius} around the entity's position, drawn as 12 to 32 sides by size. */
    CIRCLE
}
