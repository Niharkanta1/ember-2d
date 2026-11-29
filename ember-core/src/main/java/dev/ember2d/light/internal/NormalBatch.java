package dev.ember2d.light.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.ObjectMap;

/**
 * Draws the lit layers into the normal buffer (F-031, I-730) by wrapping the engine's batch: every texture with a
 * registered normal map is swapped for it (same layout, so the same coordinates), and the colour carries what the
 * normal shader needs: red = normal-mapped (1) or flat (0), green = rotation / 360, blue = flips (x 0.5, y 0.25).
 * Textures without a normal map are drawn flat, so they still cover what is behind them. Shader, blend and colour
 * changes from the drawing code are ignored while this batch is in use.
 */
public final class NormalBatch implements Batch {

    private final Batch batch;
    private final ObjectMap<Texture, Texture> normals;
    private float[] copy = new float[20 * 64];

    public NormalBatch(Batch batch, ObjectMap<Texture, Texture> normals) {
        this.batch = batch;
        this.normals = normals;
    }

    /** The colour that tells the shader how to treat the next draw. */
    private Texture prepare(Texture texture, float rotation, boolean flipX, boolean flipY) {
        Texture normal = normals.get(texture);
        if (normal == null) {
            batch.setColor(0f, 0f, 0f, 1f);
            return texture;
        }
        float r = rotation % 360f;
        if (r < 0f) {
            r += 360f;
        }
        batch.setColor(1f, r / 360f, (flipX ? 0.5f : 0f) + (flipY ? 0.25f : 0f), 1f);
        return normal;
    }

    @Override
    public void draw(Texture texture, float x, float y, float originX, float originY, float width, float height,
            float scaleX, float scaleY, float rotation, int srcX, int srcY, int srcWidth, int srcHeight, boolean flipX,
            boolean flipY) {
        Texture t = prepare(texture, rotation, flipX ^ scaleX < 0f, flipY ^ scaleY < 0f);
        batch.draw(t, x, y, originX, originY, width, height, scaleX, scaleY, rotation, srcX, srcY, srcWidth, srcHeight,
                flipX, flipY);
    }

    @Override
    public void draw(Texture texture, float x, float y, float width, float height, int srcX, int srcY, int srcWidth,
            int srcHeight, boolean flipX, boolean flipY) {
        batch.draw(prepare(texture, 0f, flipX, flipY), x, y, width, height, srcX, srcY, srcWidth, srcHeight, flipX,
                flipY);
    }

    @Override
    public void draw(Texture texture, float x, float y, int srcX, int srcY, int srcWidth, int srcHeight) {
        batch.draw(prepare(texture, 0f, false, false), x, y, srcX, srcY, srcWidth, srcHeight);
    }

    @Override
    public void draw(Texture texture, float x, float y, float width, float height, float u, float v, float u2,
            float v2) {
        batch.draw(prepare(texture, 0f, false, false), x, y, width, height, u, v, u2, v2);
    }

    @Override
    public void draw(Texture texture, float x, float y) {
        batch.draw(prepare(texture, 0f, false, false), x, y);
    }

    @Override
    public void draw(Texture texture, float x, float y, float width, float height) {
        batch.draw(prepare(texture, 0f, false, false), x, y, width, height);
    }

    /** Tile maps draw this way: the vertex colours are replaced, keeping each vertex's alpha. */
    @Override
    public void draw(Texture texture, float[] spriteVertices, int offset, int count) {
        Texture normal = normals.get(texture);
        float packed = normal == null ? Color.toFloatBits(0f, 0f, 0f, 1f) : Color.toFloatBits(1f, 0f, 0f, 1f);
        if (copy.length < count) {
            copy = new float[Math.max(count, copy.length * 2)];
        }
        System.arraycopy(spriteVertices, offset, copy, 0, count);
        for (int i = 2; i < count; i += 5) {
            copy[i] = packed;
        }
        batch.draw(normal == null ? texture : normal, copy, 0, count);
    }

    // Region draws (bullets, particles, text): drawn flat, so they cover what is behind them.

    @Override
    public void draw(TextureRegion region, float x, float y) {
        batch.setColor(0f, 0f, 0f, 1f);
        batch.draw(region, x, y);
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float width, float height) {
        batch.setColor(0f, 0f, 0f, 1f);
        batch.draw(region, x, y, width, height);
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float originX, float originY, float width, float height,
            float scaleX, float scaleY, float rotation) {
        batch.setColor(0f, 0f, 0f, 1f);
        batch.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation);
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float originX, float originY, float width, float height,
            float scaleX, float scaleY, float rotation, boolean clockwise) {
        batch.setColor(0f, 0f, 0f, 1f);
        batch.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation, clockwise);
    }

    @Override
    public void draw(TextureRegion region, float width, float height, Affine2 transform) {
        batch.setColor(0f, 0f, 0f, 1f);
        batch.draw(region, width, height, transform);
    }

    // ---- state: drawing code may not change what the normal pass set ----

    @Override
    public void begin() {
        batch.begin();
    }

    @Override
    public void end() {
        batch.end();
    }

    @Override
    public void setColor(Color tint) {
    }

    @Override
    public void setColor(float r, float g, float b, float a) {
    }

    @Override
    public Color getColor() {
        return batch.getColor();
    }

    @Override
    public void setPackedColor(float packedColor) {
    }

    @Override
    public float getPackedColor() {
        return batch.getPackedColor();
    }

    @Override
    public void flush() {
        batch.flush();
    }

    @Override
    public void disableBlending() {
    }

    @Override
    public void enableBlending() {
    }

    @Override
    public void setBlendFunction(int srcFunc, int dstFunc) {
    }

    @Override
    public void setBlendFunctionSeparate(int srcFuncColor, int dstFuncColor, int srcFuncAlpha, int dstFuncAlpha) {
    }

    @Override
    public int getBlendSrcFunc() {
        return batch.getBlendSrcFunc();
    }

    @Override
    public int getBlendDstFunc() {
        return batch.getBlendDstFunc();
    }

    @Override
    public int getBlendSrcFuncAlpha() {
        return batch.getBlendSrcFuncAlpha();
    }

    @Override
    public int getBlendDstFuncAlpha() {
        return batch.getBlendDstFuncAlpha();
    }

    @Override
    public Matrix4 getProjectionMatrix() {
        return batch.getProjectionMatrix();
    }

    @Override
    public Matrix4 getTransformMatrix() {
        return batch.getTransformMatrix();
    }

    @Override
    public void setProjectionMatrix(Matrix4 projection) {
    }

    @Override
    public void setTransformMatrix(Matrix4 transform) {
    }

    @Override
    public void setShader(ShaderProgram shader) {
    }

    @Override
    public ShaderProgram getShader() {
        return batch.getShader();
    }

    @Override
    public boolean isBlendingEnabled() {
        return batch.isBlendingEnabled();
    }

    @Override
    public boolean isDrawing() {
        return batch.isDrawing();
    }

    @Override
    public void dispose() {
    }
}
