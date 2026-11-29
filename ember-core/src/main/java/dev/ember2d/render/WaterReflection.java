package dev.ember2d.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * Mirrors the scene in water (F-035): a {@link RenderPass} that redraws the layers before the water layer, mirrored
 * about the water line, into a buffer the {@code material.water} shader samples. Add it with
 * {@code renderer.addPass(...)}; remove and dispose it in the scene's {@code exit()}. The reflection is drawn without
 * lighting and material effects.
 */
@PublicApi
public final class WaterReflection implements RenderPass, Disposable {

    private final SpriteRenderSystem sprites;
    private final String waterLayer;
    private final float scale;
    private final Matrix4 mirror = new Matrix4();
    private final Matrix4 projection = new Matrix4();
    private final MaterialLibrary library;
    private FrameBuffer buffer;
    /** The world y of the water surface; can change (rising water). */
    public float waterLineY;

    /**
     * @param scale the reflection buffer's size relative to the world image (0.25 to 1; 0.5 is soft and cheap)
     */
    public WaterReflection(Renderer renderer, SpriteRenderSystem sprites, String waterLayer, float waterLineY,
            float scale) {
        this.library = Objects.requireNonNull(renderer, "renderer").materialLibrary();
        this.sprites = Objects.requireNonNull(sprites, "sprites");
        this.waterLayer = Objects.requireNonNull(waterLayer, "waterLayer");
        this.waterLineY = waterLineY;
        this.scale = Math.max(0.25f, Math.min(1f, scale));
    }

    @Override
    public void render(RenderPassContext context) {
        int w = Math.max(1, Math.round(context.imageWidth() * scale));
        int h = Math.max(1, Math.round(context.imageHeight() * scale));
        if (buffer == null || buffer.getWidth() != w || buffer.getHeight() != h) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            buffer.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            library.setTexture(MaterialLibrary.WATER, "u_reflection", buffer.getColorBufferTexture());
        }
        // y -> 2 * waterLine - y: a point below the line shows what is above it
        mirror.idt().translate(0f, 2f * waterLineY, 0f).scale(1f, -1f, 1f);
        projection.set(context.worldCamera().combined).mul(mirror);
        Batch batch = context.batch();
        buffer.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.setProjectionMatrix(projection);
        batch.begin();
        sprites.drawLayersBefore(waterLayer, batch);
        batch.end();
        buffer.end();
    }

    @Override
    public String name() {
        return "WaterReflection";
    }

    @Override
    public void dispose() {
        library.setTexture(MaterialLibrary.WATER, "u_reflection", null);
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
    }
}
