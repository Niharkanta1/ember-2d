package dev.ember2d.tilemap;

import dev.ember2d.core.PublicApi;

/** What a per-tile shape is for (F-067); set in Tiled by the object's class/type or a {@code use} property. */
@PublicApi
public enum TileShapeUse {
    /** Physics bodies collide with it ({@code collision}). */
    COLLISION,
    /** It casts 2D light shadows ({@code occluder}). */
    OCCLUDER,
    /** Path finding treats the area as blocked ({@code nav}). */
    NAV;

    int bit() {
        return 1 << ordinal();
    }
}
