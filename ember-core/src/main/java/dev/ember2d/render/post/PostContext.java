package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.core.PublicApi;

/**
 * What an effect gets while it runs (F-034); valid only inside {@link PostEffect#apply}. Draw with
 * {@link #begin}, {@link #draw} and {@link #end}: begin binds the output and the shader (set uniforms after it), draw
 * covers the output with a texture.
 */
@PublicApi
public interface PostContext {

    /** The batch the chain draws with (not begun outside {@link #begin}/{@link #end}). */
    Batch batch();

    /** This frame's world camera (to place world positions on the image). */
    OrthographicCamera worldCamera();

    /** The stage's image size in pixels. */
    int width();

    int height();

    /** Real time in seconds, for animated effects. */
    float time();

    /**
     * A pooled scratch buffer, {@code scale} times the stage's size (0.125 to 1), smoothly filtered. The same index
     * and scale give the same buffer within a frame; its contents are not kept between frames.
     */
    PostBuffer scratch(int index, float scale);

    /** Starts drawing into {@code output} with {@code shader} (null = plain copy), blending off. */
    void begin(PostBuffer output, ShaderProgram shader);

    /** Covers the output with the texture (a post buffer's or the world image's), at the batch's colour. */
    void draw(Texture texture);

    /** Like {@link #draw}, adding to what is there (one, one blending). */
    void drawAdditive(Texture texture);

    void end();
}
