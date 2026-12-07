package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;

/**
 * The Scene View's own camera (F-050): a world centre and a scale in world units per panel pixel. Screen coordinates
 * are panel pixels with the origin at the top-left; world y points up. Pure math, no GL.
 */
final class SceneViewCamera {

    static final float MIN_UNITS_PER_PIXEL = 1f / 512f;
    static final float MAX_UNITS_PER_PIXEL = 8f;
    /** One wheel step zooms by this factor. */
    static final float WHEEL_FACTOR = 1.2f;

    private float x;
    private float y;
    private float unitsPerPixel = 1f / 16f;
    private float width = 1f;
    private float height = 1f;

    /** Sets the panel size in pixels. */
    void resize(float panelWidth, float panelHeight) {
        width = Math.max(1f, panelWidth);
        height = Math.max(1f, panelHeight);
    }

    void set(float centerX, float centerY, float worldUnitsPerPixel) {
        x = centerX;
        y = centerY;
        unitsPerPixel = MathUtils.clamp(worldUnitsPerPixel, MIN_UNITS_PER_PIXEL, MAX_UNITS_PER_PIXEL);
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    float unitsPerPixel() {
        return unitsPerPixel;
    }

    float width() {
        return width;
    }

    float height() {
        return height;
    }

    /** Moves the view with the mouse: dragging right shows what is further left. */
    void pan(float screenDx, float screenDy) {
        x -= screenDx * unitsPerPixel;
        y += screenDy * unitsPerPixel;
    }

    /** Zooms by wheel steps (positive zooms in), keeping the world point under the cursor in place. */
    void zoomAt(float wheel, float screenX, float screenY) {
        Vector2 before = screenToWorld(screenX, screenY);
        unitsPerPixel = MathUtils.clamp(unitsPerPixel * (float) Math.pow(WHEEL_FACTOR, -wheel),
                MIN_UNITS_PER_PIXEL, MAX_UNITS_PER_PIXEL);
        Vector2 after = screenToWorld(screenX, screenY);
        x += before.x - after.x;
        y += before.y - after.y;
    }

    Vector2 screenToWorld(float screenX, float screenY) {
        return new Vector2(x + (screenX - width / 2f) * unitsPerPixel, y - (screenY - height / 2f) * unitsPerPixel);
    }

    Vector2 worldToScreen(float worldX, float worldY) {
        return new Vector2((worldX - x) / unitsPerPixel + width / 2f, (y - worldY) / unitsPerPixel + height / 2f);
    }

    /** Centres a world rectangle and fits it in the panel with a small margin. */
    void frame(Rectangle bounds) {
        float w = Math.max(bounds.width, 1e-3f);
        float h = Math.max(bounds.height, 1e-3f);
        set(bounds.x + bounds.width / 2f, bounds.y + bounds.height / 2f, Math.max(w / width, h / height) * 1.15f);
    }

    /** The view width in world units. */
    float viewWidth() {
        return width * unitsPerPixel;
    }

    /** The view height in world units. */
    float viewHeight() {
        return height * unitsPerPixel;
    }

    /** Snaps a world coordinate to the nearest multiple of the grid size (Ctrl while dragging). */
    static float snap(float value, float grid) {
        return grid > 0f ? Math.round(value / grid) * grid : value;
    }

    /** Sets a libGDX camera to draw exactly this view. */
    void apply(OrthographicCamera camera) {
        camera.viewportWidth = viewWidth();
        camera.viewportHeight = viewHeight();
        camera.zoom = 1f;
        camera.position.set(x, y, 0f);
        camera.up.set(0f, 1f, 0f);
        camera.direction.set(0f, 0f, -1f);
        camera.update();
    }
}
