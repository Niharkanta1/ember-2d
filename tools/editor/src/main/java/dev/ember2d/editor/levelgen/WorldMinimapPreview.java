package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.common.minimap.MinimapStyle;
import dev.ember2d.kit.common.minimap.MinimapWidget;
import java.util.Set;

/**
 * The World tab's minimap preview (F-082): the game's own {@link MinimapData} and {@link MinimapWidget} (kit-common,
 * F-081) with the plain style, drawn into a frame buffer that the tab shows. Every cell visited, or only the rooms
 * entered so far in the progression check's discovery order.
 */
final class WorldMinimapPreview implements Disposable {

    private SpriteBatch batch;
    private Texture white;
    private Stage stage;
    private FrameBuffer buffer;
    private Object drawnKey;

    /** Visits the cells shown: all filled cells ({@code rooms} null) or the cells of those rooms. */
    static Exploration exploration(MinimapData data, Set<String> rooms) {
        Exploration e = new Exploration(data);
        for (int cell = 0; cell < data.cellCount(); cell++) {
            if (!data.filled(cell) || rooms != null && !rooms.contains(data.room(cell))) {
                continue;
            }
            int col = cell % data.columns();
            int row = cell / data.columns();
            e.visit(data.originX() + (col + 0.5f) * data.cellWidth(), data.originY() + (row + 0.5f) * data.cellHeight());
        }
        return e;
    }

    /**
     * Draws the widget (if anything changed) and returns the buffer's texture handle.
     *
     * @param key     changes when the data, the cells shown or the size change
     * @param playerX world position of the player dot, NaN for none
     */
    int render(Object key, MinimapData data, Exploration exploration, int width, int height, float playerX,
            float playerY) {
        if (batch == null) {
            batch = new SpriteBatch();
            Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(1f, 1f, 1f, 1f);
            p.fill();
            white = new Texture(p);
            p.dispose();
            stage = new Stage(new ScreenViewport(), batch);
        }
        if (buffer == null || buffer.getWidth() != width || buffer.getHeight() != height) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
            drawnKey = null;
        }
        if (!key.equals(drawnKey)) {
            MinimapStyle style = MinimapStyle.plain(new TextureRegion(white));
            MinimapWidget widget = new MinimapWidget(data, exploration, style);
            float fit = Math.min(width / (data.columns() * style.cellPixels + 2f),
                    height / (data.rows() * style.cellPixels + 2f));
            widget.setScale(fit);
            widget.setBounds(0f, 0f, width, height);
            if (!Float.isNaN(playerX)) {
                widget.setPlayer(playerX, playerY);
            }
            stage.clear();
            stage.addActor(widget);
            stage.getViewport().update(width, height, true);
            buffer.begin();
            try {
                Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
                stage.getViewport().apply(true);
                stage.draw();
            } finally {
                buffer.end();
            }
            drawnKey = key;
        }
        return buffer.getColorBufferTexture().getTextureObjectHandle();
    }

    /** Draws again on the next call. */
    void invalidate() {
        drawnKey = null;
    }

    @Override
    public void dispose() {
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
        if (stage != null) {
            stage.dispose();
            stage = null;
        }
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
        if (white != null) {
            white.dispose();
            white = null;
        }
    }
}
