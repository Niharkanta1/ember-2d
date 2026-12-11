package dev.ember2d.demo.minimap;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.input.Input;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.FullMapView;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.common.minimap.MinimapStyle;
import dev.ember2d.kit.common.minimap.MinimapWidget;
import dev.ember2d.ui.Ui;
import java.util.Locale;

/**
 * The minimap of a scene (F-081): the corner minimap (top right, 96 x 64 UI pixels) and the full map on the
 * {@code map} action (M, Tab, Select on gamepads, the M button on phones), with the draw time of both measured. On
 * phones the corner minimap sits below the top-right buttons.
 */
final class MapUi implements Disposable {

    private final Texture white;
    final MinimapStyle style;
    final MinimapData data;
    final MinimapWidget mini;
    final FullMapView full;
    private Exploration exploration;
    private long drawNanos;
    private long drawMaxNanos;
    private int drawFrames;
    private boolean wasOpen;
    private static final dev.ember2d.core.Log LOG = dev.ember2d.core.Log.get("demo");

    MapUi(Ui ui, Input input, MinimapData data, Exploration exploration, BitmapFont font) {
        this.data = data;
        this.exploration = exploration;
        Pixmap pixel = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixel.setColor(Color.WHITE);
        pixel.fill();
        white = new Texture(pixel);
        pixel.dispose();
        style = MinimapStyle.plain(new TextureRegion(white));
        style.font = font;
        style.iconColours.put("chest", new Color(1f, 0.85f, 0.3f, 1f));

        mini = new MinimapWidget(data, exploration, style);
        Table corner = new Table();
        corner.setFillParent(true);
        corner.top().right().pad(4f);
        if (input.touchControlsActive()) {
            corner.padTop(40f);   // below the C, M and S buttons in the top right corner on phones
        }
        corner.add(new Timed<>(mini)).size(96f, 64f);
        ui.stage().addActor(corner);

        full = new FullMapView(data, exploration, style);
        Timed<FullMapView> fullBox = new Timed<>(full);
        fullBox.fill();
        fullBox.setFillParent(true);
        ui.stage().addActor(fullBox);
    }

    /** Every frame: the player's world position, the map key and the full map's pan and zoom. */
    void update(Input input, float delta, float playerX, float playerY) {
        exploration.visit(playerX, playerY);
        mini.setPlayer(playerX, playerY);
        full.setPlayer(playerX, playerY);
        if (input.justPressed("map")) {
            full.toggle();
        }
        full.update(input, delta);
        if (full.isOpen() != wasOpen) {
            wasOpen = full.isOpen();
            LOG.info("Minimap full map " + (wasOpen ? "opened" : "closed") + ", " + exploration.markers().size()
                    + " markers");
        }
    }

    boolean open() {
        return full.isOpen();
    }

    Exploration exploration() {
        return exploration;
    }

    void setExploration(Exploration e) {
        exploration = e;
        mini.setExploration(e);
        full.setExploration(e);
    }

    /** Average and longest draw time of both maps since the last call, and resets them. */
    String drawTimes() {
        String s = String.format(Locale.ROOT, "map draw avg %.3f ms, max %.3f ms over %d frames",
                drawFrames == 0 ? 0f : drawNanos / 1e6f / drawFrames, drawMaxNanos / 1e6f, drawFrames);
        drawNanos = 0L;
        drawMaxNanos = 0L;
        drawFrames = 0;
        return s;
    }

    @Override
    public void dispose() {
        white.dispose();
    }

    /** Measures the time its child takes to draw (the batch calls and the clip flush). */
    private final class Timed<T extends com.badlogic.gdx.scenes.scene2d.Actor> extends Container<T> {

        Timed(T actor) {
            super(actor);
            fill();
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            long start = System.nanoTime();
            super.draw(batch, parentAlpha);
            long t = System.nanoTime() - start;
            drawNanos += t;
            drawMaxNanos = Math.max(drawMaxNanos, t);
            if (getActor() == mini) {
                drawFrames++;
            }
        }
    }
}
