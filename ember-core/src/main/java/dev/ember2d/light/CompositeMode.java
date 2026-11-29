package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** How the lightmap is applied to the lit layers (F-031). */
@PublicApi
public enum CompositeMode {
    /** World x light: at full light the art keeps its exact colours (palette pixel art). */
    MULTIPLY,
    /** World x light x 2: lights can brighten up to twice the art's colour (HD highlights). */
    MULTIPLY_2X
}
