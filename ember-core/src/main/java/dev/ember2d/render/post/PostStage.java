package dev.ember2d.render.post;

import dev.ember2d.core.PublicApi;

/** Where an effect runs (F-034). */
@PublicApi
public enum PostStage {
    /** On the world image at the virtual resolution, before it is scaled to the window: stays pixelated, cheap. */
    WORLD,
    /** On the image scaled to the window: smooth, at full resolution. */
    SCREEN
}
