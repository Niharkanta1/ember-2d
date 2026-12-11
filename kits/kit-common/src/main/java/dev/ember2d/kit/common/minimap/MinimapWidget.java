package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * The corner minimap (F-081): the map around the player at the style's fixed scale, clipped to the widget, with
 * icons, markers and the player dot. Call {@link #setPlayer} every frame with the player's world position. Nothing is
 * allocated per frame.
 */
@PublicApi
public final class MinimapWidget extends Widget {

    private final MinimapData data;
    private Exploration exploration;
    private final MinimapStyle style;
    private final MinimapPainter painter = new MinimapPainter();
    private float playerX = Float.NaN;
    private float playerY = Float.NaN;
    private float scale = 1f;

    public MinimapWidget(MinimapData data, Exploration exploration, MinimapStyle style) {
        this.data = Objects.requireNonNull(data, "data");
        this.exploration = Objects.requireNonNull(exploration, "exploration");
        this.style = Objects.requireNonNull(style, "style");
        setSize(getPrefWidth(), getPrefHeight());
    }

    /** The player's world position (the map is centred on it). */
    public void setPlayer(float worldX, float worldY) {
        this.playerX = worldX;
        this.playerY = worldY;
    }

    /** Draws at {@code scale} times the style's cell size (zoomed minimaps). */
    public void setScale(float mapScale) {
        this.scale = Math.max(0.1f, mapScale);
    }

    /** Shows another exploration of the same map (after loading a save). */
    public void setExploration(Exploration e) {
        if (e.data() != data) {
            throw new IllegalArgumentException("The exploration belongs to another map");
        }
        this.exploration = e;
    }

    @Override
    public float getPrefWidth() {
        return 96f;
    }

    @Override
    public float getPrefHeight() {
        return 64f;
    }

    /** Cells drawn in the last frame. */
    public int drawnCells() {
        return painter.drawnCells;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        validate();
        float a = getColor().a * parentAlpha;
        float x = getX();
        float y = getY();
        float w = getWidth();
        float h = getHeight();
        painter.rect(batch, style, style.background, x, y, w, h, a);
        float cx = Float.isNaN(playerX) ? data.originX() + data.columns() * data.cellWidth() / 2f : playerX;
        float cy = Float.isNaN(playerY) ? data.originY() + data.rows() * data.cellHeight() / 2f : playerY;
        if (clipBegin(x, y, w, h)) {
            painter.draw(batch, data, exploration, style, x, y, w, h, cx, cy, style.pixelsPerUnit(data) * scale,
                    playerX, playerY, a);
            batch.flush();
            clipEnd();
        }
        float lw = style.lineWidth;
        painter.rect(batch, style, style.frame, x, y, w, lw, a);
        painter.rect(batch, style, style.frame, x, y + h - lw, w, lw, a);
        painter.rect(batch, style, style.frame, x, y, lw, h, a);
        painter.rect(batch, style, style.frame, x + w - lw, y, lw, h, a);
    }
}
