package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** The shape of a {@link Light} (F-031). */
@PublicApi
public enum LightType {
    /** Light in all directions, fading out at {@code radius}. */
    POINT,
    /** A cone around {@code angle}: full inside {@code innerAngle}, fading to nothing at {@code outerAngle}. */
    SPOT
}
