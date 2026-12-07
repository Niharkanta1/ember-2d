package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMapImageLayer;
import java.util.List;

/**
 * Makes parallax layers sit where the game camera would put them (F-050). libGDX places a layer with parallax
 * {@code p} at {@code offset - viewLeft * (p - 1)}: it depends on the view's left and bottom edges, not its centre.
 * The Scene View is wider than the game view, so for the duration of one draw each parallax layer is shifted by
 * {@code (sceneViewLeft - gameViewLeft) * (p - 1)}, which equals the game's result for a game camera centred where
 * the Scene View is. {@link #restore()} puts every offset back.
 */
public final class ParallaxMatch {

    private final List<MapLayer> layers;
    private final float[] savedX;
    private final float[] savedY;
    private boolean applied;

    public ParallaxMatch(List<MapLayer> leafLayers) {
        this.layers = List.copyOf(leafLayers);
        this.savedX = new float[layers.size()];
        this.savedY = new float[layers.size()];
    }

    /**
     * Shifts the layers for one draw.
     *
     * @param leftDelta   scene view left edge minus game view left edge, world units
     * @param bottomDelta scene view bottom edge minus game view bottom edge, world units
     */
    public void apply(float leftDelta, float bottomDelta, float pixelsPerUnit) {
        if (applied) {
            restore();
        }
        for (int i = 0; i < layers.size(); i++) {
            MapLayer layer = layers.get(i);
            float dx = leftDelta * (layer.getParallaxX() - 1f) * pixelsPerUnit;
            float dy = bottomDelta * (layer.getParallaxY() - 1f) * pixelsPerUnit;
            if (layer instanceof TiledMapImageLayer image) {
                savedX[i] = image.getX();
                savedY[i] = image.getY();
                image.setX(savedX[i] + dx);
                image.setY(savedY[i] + dy);
            } else {
                savedX[i] = layer.getOffsetX();
                savedY[i] = layer.getOffsetY();
                layer.setOffsetX(savedX[i] + dx);
                layer.setOffsetY(savedY[i] - dy);   // Tiled offsets are y-down
            }
        }
        applied = true;
    }

    public void restore() {
        if (!applied) {
            return;
        }
        for (int i = 0; i < layers.size(); i++) {
            MapLayer layer = layers.get(i);
            if (layer instanceof TiledMapImageLayer image) {
                image.setX(savedX[i]);
                image.setY(savedY[i]);
            } else {
                layer.setOffsetX(savedX[i]);
                layer.setOffsetY(savedY[i]);
            }
        }
        applied = false;
    }
}
