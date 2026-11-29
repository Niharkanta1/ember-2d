package dev.ember2d.render;

import dev.ember2d.core.PublicApi;

/**
 * Drawing into the pass's own frame buffers before the world is drawn (F-031, I-700): lightmaps, normal buffers,
 * minimaps, glow buffers. Registered with {@link Renderer#addPass}; called once per frame, in the order added, after
 * this frame's camera is final (follow, shake and pixel snapping applied) and before the world image is bound.
 *
 * <p>A pass may bind frame buffers, change blending, shaders, colour masks and scissors, and begin and end the batch.
 * The renderer restores the GL state after each pass. If a pass throws, in dev mode the game stops with the pass's
 * name; in release the error is logged once and the pass is removed. Remove passes in the scene's {@code exit()}.
 */
@PublicApi
public interface RenderPass {

    /** Draws this frame's content of the pass. */
    void render(RenderPassContext context);

    /** The name used in diagnostics and errors. */
    default String name() {
        return getClass().getSimpleName();
    }
}
