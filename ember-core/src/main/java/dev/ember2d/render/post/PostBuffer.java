package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import dev.ember2d.core.PublicApi;

/**
 * An off-screen image the post chain draws into (F-034). Its texture is in OpenGL orientation (row 0 at the bottom);
 * {@link PostContext#draw} handles that.
 */
@PublicApi
public interface PostBuffer {

    Texture texture();

    int width();

    int height();
}
