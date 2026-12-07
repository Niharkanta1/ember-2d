package dev.ember2d.editor.sceneview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Parallax layers in the Scene View sit where the game camera puts them (F-050). Image layers use the same rule on
 * their position; they need a GL texture to construct, so they are checked in the manual smoke test.
 */
class ParallaxMatchTest {

    private static final float PPU = 16f;
    private static final float UNIT = 1f / PPU;

    /** libGDX's OrthogonalTiledMapRenderer: the layer's x offset in world units for a view's left edge. */
    private static float tileLayerX(TiledMapTileLayer layer, float viewLeft) {
        return layer.getRenderOffsetX() * UNIT - viewLeft * (layer.getParallaxX() - 1f);
    }

    private static float tileLayerY(TiledMapTileLayer layer, float viewBottom) {
        return -layer.getRenderOffsetY() * UNIT - viewBottom * (layer.getParallaxY() - 1f);
    }

    @Test
    void aWiderViewDrawsParallaxLayersWhereTheGameDoes() {
        TiledMapTileLayer background = new TiledMapTileLayer(10, 10, 16, 16);
        background.setParallaxX(0.5f);
        background.setParallaxY(0.25f);
        background.setOffsetX(8f);
        background.setOffsetY(-4f);
        TiledMapTileLayer ground = new TiledMapTileLayer(10, 10, 16, 16);

        float centreX = 30f;
        float centreY = 12f;
        float gameW = 20f;
        float gameH = 11.25f;
        float viewW = 64f;
        float viewH = 36f;
        float gameLeft = centreX - gameW / 2f;
        float gameBottom = centreY - gameH / 2f;
        float viewLeft = centreX - viewW / 2f;
        float viewBottom = centreY - viewH / 2f;
        float expectedX = tileLayerX(background, gameLeft);
        float expectedY = tileLayerY(background, gameBottom);
        float groundX = tileLayerX(ground, gameLeft);

        ParallaxMatch match = new ParallaxMatch(List.of(background, ground));
        match.apply((gameW - viewW) / 2f, (gameH - viewH) / 2f, PPU);
        assertThat(tileLayerX(background, viewLeft)).isCloseTo(expectedX, within(1e-4f));
        assertThat(tileLayerY(background, viewBottom)).isCloseTo(expectedY, within(1e-4f));
        assertThat(tileLayerX(ground, viewLeft)).isCloseTo(groundX, within(1e-4f));   // parallax 1: unchanged

        match.restore();
        assertThat(background.getOffsetX()).isEqualTo(8f);
        assertThat(background.getOffsetY()).isEqualTo(-4f);
        assertThat(ground.getOffsetX()).isZero();
    }
}
