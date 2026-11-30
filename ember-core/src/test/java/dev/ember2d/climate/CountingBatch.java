package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.math.Matrix4;
import java.util.List;

/**
 * A batch without GL that counts draw calls like SpriteBatch (a new call whenever the texture changes or on flush)
 * and, when given a list, records region draws as {x, y, originX, originY, height, rotation}. Allocation-free when
 * not recording.
 */
final class CountingBatch implements Batch {

    final Matrix4 projection = new Matrix4();
    final Matrix4 transform = new Matrix4();
    final Color color = new Color(Color.WHITE);
    final List<float[]> record;
    int renderCalls;
    int pending;
    Texture last;
    boolean drawing;

    CountingBatch(Matrix4 view, List<float[]> record) {
        projection.set(view);
        this.record = record;
    }

    private void region(TextureRegion r, float x, float y, float ox, float oy, float h, float rotation) {
        if (last != null && last != r.getTexture()) {
            flush();
        }
        last = r.getTexture();
        pending++;
        if (record != null) {
            record.add(new float[] {x, y, ox, oy, h, rotation});
        }
    }

    @Override
    public void begin() {
        drawing = true;
        renderCalls = 0;
    }

    @Override
    public void end() {
        flush();
        drawing = false;
    }

    @Override
    public void flush() {
        if (pending > 0) {
            renderCalls++;
            pending = 0;
        }
    }

    @Override
    public void draw(TextureRegion r, float x, float y) {
        region(r, x, y, 0f, 0f, r.getRegionHeight(), 0f);
    }

    @Override
    public void draw(TextureRegion r, float x, float y, float w, float h) {
        region(r, x, y, w / 2f, h / 2f, h, 0f);
    }

    @Override
    public void draw(TextureRegion r, float x, float y, float ox, float oy, float w, float h, float sx, float sy,
            float rotation) {
        region(r, x, y, ox, oy, h, rotation);
    }

    @Override
    public void draw(TextureRegion r, float x, float y, float ox, float oy, float w, float h, float sx, float sy,
            float rotation, boolean clockwise) {
        region(r, x, y, ox, oy, h, rotation);
    }

    @Override
    public void draw(TextureRegion r, float w, float h, Affine2 t) {
        region(r, t.m02, t.m12, 0f, 0f, h, 0f);
    }

    @Override
    public void setColor(Color tint) {
        color.set(tint);
    }

    @Override
    public void setColor(float r, float g, float b, float a) {
        color.set(r, g, b, a);
    }

    @Override
    public Color getColor() {
        return color;
    }

    @Override
    public void setPackedColor(float packed) {
        Color.abgr8888ToColor(color, packed);
    }

    @Override
    public float getPackedColor() {
        return color.toFloatBits();
    }

    @Override
    public Matrix4 getProjectionMatrix() {
        return projection;
    }

    @Override
    public Matrix4 getTransformMatrix() {
        return transform;
    }

    @Override
    public void setProjectionMatrix(Matrix4 m) {
        projection.set(m);
    }

    @Override
    public void setTransformMatrix(Matrix4 m) {
        transform.set(m);
    }

    @Override
    public boolean isDrawing() {
        return drawing;
    }

    // texture draws and state the layer does not use
    @Override
    public void draw(Texture t, float x, float y, float ox, float oy, float w, float h, float sx, float sy, float r,
            int srcX, int srcY, int srcW, int srcH, boolean fx, boolean fy) {
    }

    @Override
    public void draw(Texture t, float x, float y, float w, float h, int srcX, int srcY, int srcW, int srcH, boolean fx,
            boolean fy) {
    }

    @Override
    public void draw(Texture t, float x, float y, int srcX, int srcY, int srcW, int srcH) {
    }

    @Override
    public void draw(Texture t, float x, float y, float w, float h, float u, float v, float u2, float v2) {
    }

    @Override
    public void draw(Texture t, float x, float y) {
    }

    @Override
    public void draw(Texture t, float x, float y, float w, float h) {
    }

    @Override
    public void draw(Texture t, float[] vertices, int offset, int count) {
    }

    @Override
    public void disableBlending() {
    }

    @Override
    public void enableBlending() {
    }

    @Override
    public void setBlendFunction(int src, int dst) {
    }

    @Override
    public void setBlendFunctionSeparate(int a, int b, int c, int d) {
    }

    @Override
    public int getBlendSrcFunc() {
        return 0;
    }

    @Override
    public int getBlendDstFunc() {
        return 0;
    }

    @Override
    public int getBlendSrcFuncAlpha() {
        return 0;
    }

    @Override
    public int getBlendDstFuncAlpha() {
        return 0;
    }

    @Override
    public void setShader(ShaderProgram shader) {
    }

    @Override
    public ShaderProgram getShader() {
        return null;
    }

    @Override
    public boolean isBlendingEnabled() {
        return true;
    }

    @Override
    public void dispose() {
    }
}
