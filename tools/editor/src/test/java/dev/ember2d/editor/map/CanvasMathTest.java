package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/**
 * Painting hits the cell drawn under the cursor (F-056): the canvas's cell math matches libGDX's parallax placement
 * ({@code offset - viewLeft * (p - 1)}) for a game camera centred on the canvas.
 */
class CanvasMathTest {

    private static final float PPU = 16f;

    @Test
    void withoutParallaxOrOffsetCellsSitOnTheMapGrid() {
        float sx = CanvasMath.shiftX(0f, 1f, 123f, PPU);
        float sy = CanvasMath.shiftY(0f, 1f, -40f, PPU);
        assertThat(sx).isZero();
        assertThat(sy).isZero();
        // a 10 x 6 map of 1 x 1 world units: world (2.5, 0.5) is column 2, bottom row = Tiled row 5
        assertThat(CanvasMath.cell(2.5f, 0.5f, sx, sy, 1f, 1f, 6)).containsExactly(2, 5);
        assertThat(CanvasMath.cell(0.1f, 5.9f, sx, sy, 1f, 1f, 6)).containsExactly(0, 0);
        assertThat(CanvasMath.cell(-0.1f, 6.1f, sx, sy, 1f, 1f, 6)).as("outside").containsExactly(-1, -1);
    }

    @Test
    void halfParallaxFollowsTheGameCamera() {
        // libGDX: drawn x = tileX + offset/ppu - viewLeft * (p - 1); the game camera's left edge is 20
        float gameLeft = 20f;
        float sx = CanvasMath.shiftX(0f, 0.5f, gameLeft, PPU);
        assertThat(sx).isEqualTo(10f);
        // the cell drawn at world x 13.5 is column 3 of the layer
        assertThat(CanvasMath.cell(13.5f, 0.5f, sx, 0f, 1f, 1f, 6)[0]).isEqualTo(3);
        float[] corner = CanvasMath.cellCorner(3, 5, sx, 0f, 1f, 1f, 6);
        assertThat(corner[0]).isEqualTo(13f);
        assertThat(corner[1]).isZero();
    }

    @Test
    void tiledOffsetsArePixelsWithYDown() {
        float sx = CanvasMath.shiftX(32f, 1f, 0f, PPU);
        float sy = CanvasMath.shiftY(16f, 1f, 0f, PPU);
        assertThat(sx).isEqualTo(2f);
        assertThat(sy).as("an offset of +16 px moves the layer down one unit").isEqualTo(-1f);
        assertThat(CanvasMath.cell(2.5f, -0.5f, sx, sy, 1f, 1f, 6)).containsExactly(0, 5);
    }

    @Test
    void cellAndCornerAreInverse() {
        float sx = CanvasMath.shiftX(7f, 0.25f, 31f, PPU);
        float sy = CanvasMath.shiftY(-3f, 0.75f, 12f, PPU);
        for (int x = 0; x < 5; x++) {
            for (int y = 0; y < 4; y++) {
                float[] c = CanvasMath.cellCorner(x, y, sx, sy, 0.5f, 0.75f, 4);
                assertThat(CanvasMath.cell(c[0] + 0.25f, c[1] + 0.375f, sx, sy, 0.5f, 0.75f, 4))
                        .containsExactly(x, y);
                assertThat(c[0]).isCloseTo(x * 0.5f + sx, within(1e-5f));
            }
        }
    }
}
