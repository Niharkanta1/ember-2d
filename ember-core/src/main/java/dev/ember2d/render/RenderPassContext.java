package dev.ember2d.render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.PublicApi;

/** What a {@link RenderPass} gets each frame (F-031, I-700). Valid only during {@link RenderPass#render}. */
@PublicApi
public interface RenderPassContext {

    /** The engine's batch, not begun. Set any projection; the renderer restores the batch's state afterwards. */
    Batch batch();

    /** This frame's world camera, final: the world pass is drawn with exactly this camera. */
    OrthographicCamera worldCamera();

    /** The visible world rectangle in world units. Returns {@code out}. */
    Rectangle view(Rectangle out);

    /**
     * Width of the world image in pixels: the virtual width (wider in fill mode) in the pixel-perfect modes, the width
     * of the world's window area in {@code SMOOTH}. Size frame buffers that cover the view from this.
     */
    int imageWidth();

    /** Height of the world image in pixels; see {@link #imageWidth()}. */
    int imageHeight();

    /** Virtual pixels per world unit. */
    float pixelsPerUnit();

    RenderMode mode();
}
