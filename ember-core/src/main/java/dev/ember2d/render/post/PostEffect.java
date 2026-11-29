package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;

/**
 * One screen effect in the {@link PostProcessing} chain (F-034). The chain hands it the image so far and a buffer to
 * draw the result into. Built-in effects have public fields (tweenable) and an {@code enabled} flag and {@code amount}
 * multiplier; {@link ShaderEffect} is the easy way to write one.
 */
@PublicApi
public interface PostEffect extends Disposable {

    PostStage stage();

    /** False skips it: disabled, or an amount of 0. */
    boolean active();

    /** Draws {@code input} with the effect into {@code output}. */
    void apply(PostContext context, Texture input, PostBuffer output);

    default String name() {
        return getClass().getSimpleName();
    }

    @Override
    default void dispose() {
    }
}
