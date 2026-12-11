package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.PublicApi;
import dev.ember2d.input.Input;
import java.util.Objects;

/**
 * The full-screen map (F-081): the whole map fitted to the widget, zoom from fitted to {@value #MAX_ZOOM} times, pan
 * by dragging or with an axis, zoom with the mouse wheel, pinch or two actions, a legend of the icons, and markers the
 * player places by tapping (tap a marker again to remove it). Hidden while closed; give it the whole screen
 * ({@code setFillParent(true)}) and call {@link #update(Input, float)} every frame. Touches on the game's on-screen
 * controls (buttons, stick) pass through the open map to them, so the button that opened the map closes it again.
 */
@PublicApi
public final class FullMapView extends Widget {

    public static final float MAX_ZOOM = 4f;

    private final MinimapData data;
    private Exploration exploration;
    private final MinimapStyle style;
    private final MinimapPainter painter = new MinimapPainter();
    private final Vector2 tmp = new Vector2();
    private final Vector2 hitTmp = new Vector2();
    private final Vector3 circle = new Vector3();
    private Input input;
    private final Array<String> legend = new Array<>();
    private float centreX;
    private float centreY;
    private float zoom = 1f;
    private float pinchStartZoom = 1f;
    private float playerX = Float.NaN;
    private float playerY = Float.NaN;
    private boolean markersEnabled = true;
    private String markerIcon = "marker";
    /** Input names read by {@link #update}: a 2D axis to pan, and actions to zoom in and out. */
    public String panAxis = "move";
    public String zoomInAction = "map_zoom_in";
    public String zoomOutAction = "map_zoom_out";

    public FullMapView(MinimapData data, Exploration exploration, MinimapStyle style) {
        this.data = Objects.requireNonNull(data, "data");
        this.exploration = Objects.requireNonNull(exploration, "exploration");
        this.style = Objects.requireNonNull(style, "style");
        setVisible(false);
        centreOnMap();
        for (MapIcon icon : data.icons()) {
            if (!legend.contains(icon.icon(), false)) {
                legend.add(icon.icon());
            }
        }
        addListener(new ActorGestureListener() {
            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY) {
                FullMapView.this.pan(-deltaX / ppu(), -deltaY / ppu());
            }

            @Override
            public void touchDown(InputEvent event, float x, float y, int pointer, int button) {
                pinchStartZoom = zoom;
            }

            @Override
            public void zoom(InputEvent event, float initialDistance, float distance) {
                if (initialDistance > 0f) {
                    setZoom(pinchStartZoom * distance / initialDistance);
                }
            }

            @Override
            public void tap(InputEvent event, float x, float y, int count, int button) {
                if (markersEnabled) {
                    toWorld(x, y, tmp);
                    toggleMarker(tmp.x, tmp.y);
                }
            }
        });
        addListener(new InputListener() {
            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                setZoom(zoom * (amountY > 0f ? 0.8f : 1.25f));
                return true;
            }
        });
    }

    public void open() {
        setVisible(true);
        zoom = 1f;
        if (Float.isNaN(playerX)) {
            centreOnMap();
        } else {
            centreX = playerX;
            centreY = playerY;
            clampCentre();
        }
    }

    public void close() {
        setVisible(false);
    }

    /** Opens a closed map, closes an open one; returns whether it is open now. */
    public boolean toggle() {
        if (isOpen()) {
            close();
        } else {
            open();
        }
        return isOpen();
    }

    public boolean isOpen() {
        return isVisible();
    }

    public void setPlayer(float worldX, float worldY) {
        playerX = worldX;
        playerY = worldY;
    }

    public void setExploration(Exploration e) {
        if (e.data() != data) {
            throw new IllegalArgumentException("The exploration belongs to another map");
        }
        this.exploration = e;
    }

    /** Whether taps place and remove markers (default true), and the icon they get. */
    public void setMarkers(boolean enabled, String icon) {
        this.markersEnabled = enabled;
        this.markerIcon = icon == null ? "marker" : icon;
    }

    /** Pans and zooms with the input's axis and actions (keys, gamepad); call every frame while the game runs. */
    public void update(Input input, float delta) {
        this.input = input;
        if (!isOpen()) {
            return;
        }
        if (input.hasAction(panAxis)) {
            input.axis2(panAxis, tmp);
            float speed = 0.8f * getWidth() / ppu();   // most of a screen per second
            pan(tmp.x * speed * delta, tmp.y * speed * delta);
        }
        if (input.hasAction(zoomInAction) && input.pressed(zoomInAction)) {
            setZoom(zoom * (1f + 1.5f * delta));
        }
        if (input.hasAction(zoomOutAction) && input.pressed(zoomOutAction)) {
            setZoom(zoom / (1f + 1.5f * delta));
        }
    }

    /** Touches on the on-screen controls are not the map's: the UI passes them on to the game's input. */
    @Override
    public Actor hit(float x, float y, boolean touchable) {
        if (input != null && input.touchControlsActive() && getStage() != null && Gdx.graphics != null) {
            localToScreenCoordinates(hitTmp.set(x, y));   // window pixels, y down
            if (overTouchControl(hitTmp.x, Gdx.graphics.getHeight() - hitTmp.y)) {
                return null;
            }
        }
        return super.hit(x, y, touchable);
    }

    /** Whether a window point (pixels, y up) lies on one of the input's on-screen controls. */
    boolean overTouchControl(float windowX, float windowY) {
        if (input == null || !input.touchControlsActive()) {
            return false;
        }
        for (String name : input.touchControlNames()) {
            if (input.touchControlCircle(name, circle)) {
                float dx = windowX - circle.x;
                float dy = windowY - circle.y;
                if (dx * dx + dy * dy <= circle.z * circle.z) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Moves the view by world units (kept on the map). */
    public void pan(float dx, float dy) {
        centreX += dx;
        centreY += dy;
        clampCentre();
    }

    /** 1 is the whole map fitted; up to {@value #MAX_ZOOM}. */
    public void setZoom(float z) {
        zoom = MathUtils.clamp(z, 1f, MAX_ZOOM);
        clampCentre();
    }

    public float zoom() {
        return zoom;
    }

    public float centreX() {
        return centreX;
    }

    public float centreY() {
        return centreY;
    }

    /** Places a marker at a world position, or removes the one there; true if a marker was placed. */
    public boolean toggleMarker(float worldX, float worldY) {
        float radius = style.iconPixels / ppu();
        if (exploration.removeMarker(worldX, worldY, radius)) {
            return false;
        }
        return exploration.addMarker(worldX, worldY, markerIcon);
    }

    /** A point of the widget (local UI pixels) in world units. */
    public Vector2 toWorld(float localX, float localY, Vector2 out) {
        float ppu = ppu();
        return out.set(centreX + (localX - getWidth() / 2f) / ppu, centreY + (localY - getHeight() / 2f) / ppu);
    }

    /** UI pixels per world unit at the current zoom. */
    public float ppu() {
        float mapW = data.columns() * data.cellWidth();
        float mapH = data.rows() * data.cellHeight();
        float w = getWidth() > 0f ? getWidth() : 320f;
        float h = getHeight() > 0f ? getHeight() : 180f;
        return Math.min(w / mapW, h / mapH) * 0.9f * zoom;
    }

    private void centreOnMap() {
        centreX = data.originX() + data.columns() * data.cellWidth() / 2f;
        centreY = data.originY() + data.rows() * data.cellHeight() / 2f;
    }

    private void clampCentre() {
        float x0 = data.originX();
        float y0 = data.originY();
        float x1 = x0 + data.columns() * data.cellWidth();
        float y1 = y0 + data.rows() * data.cellHeight();
        centreX = MathUtils.clamp(centreX, x0, x1);
        centreY = MathUtils.clamp(centreY, y0, y1);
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
        painter.rect(batch, style, style.background, x, y, w, h, Math.min(1f, a * 1.3f));
        if (clipBegin(x, y, w, h)) {
            painter.draw(batch, data, exploration, style, x, y, w, h, centreX, centreY, ppu(), playerX, playerY, a);
            batch.flush();
            clipEnd();
        }
        BitmapFont font = style.font;
        if (font != null) {
            float lineH = font.getLineHeight() + 2f;
            float ly = y + 6f + lineH * (legend.size + (exploration.markers().isEmpty() ? 0 : 1));
            for (int i = 0; i < legend.size; i++) {
                legendLine(batch, font, legend.get(i), x + 6f, ly, a);
                ly -= lineH;
            }
            if (!exploration.markers().isEmpty()) {
                legendLine(batch, font, markerIcon, x + 6f, ly, a);
            }
        }
    }

    private void legendLine(Batch batch, BitmapFont font, String name, float x, float y, float a) {
        float half = style.iconPixels / 2f;
        painter.drawIcon(batch, style, name, x + half, y - font.getCapHeight() / 2f, half, a);
        batch.setColor(1f, 1f, 1f, 1f);
        font.setColor(1f, 1f, 1f, a);
        font.draw(batch, name, x + style.iconPixels + 4f, y);
    }

    @Override
    public float getPrefWidth() {
        return 320f;
    }

    @Override
    public float getPrefHeight() {
        return 180f;
    }
}
