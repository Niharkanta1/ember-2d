package dev.ember2d.render.post.internal;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;

/**
 * A post buffer on a libGDX {@link FrameBuffer} (F-034), RGBA8888 without depth; linear filtering when smooth,
 * nearest otherwise (pixel art at the {@code WORLD} stage). libGDX rebuilds it after an Android context loss.
 */
public final class FrameBufferPostBuffer implements PostPipeline.Buffer {

    private final FrameBuffer buffer;

    public FrameBufferPostBuffer(int width, int height, boolean smooth) {
        buffer = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
        Texture.TextureFilter filter = smooth ? Texture.TextureFilter.Linear : Texture.TextureFilter.Nearest;
        buffer.getColorBufferTexture().setFilter(filter, filter);
        buffer.getColorBufferTexture().setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
    }

    @Override
    public Texture texture() {
        return buffer.getColorBufferTexture();
    }

    @Override
    public int width() {
        return buffer.getWidth();
    }

    @Override
    public int height() {
        return buffer.getHeight();
    }

    @Override
    public void begin() {
        buffer.begin();
    }

    @Override
    public void end() {
        buffer.end();
    }

    @Override
    public void dispose() {
        buffer.dispose();
    }
}
