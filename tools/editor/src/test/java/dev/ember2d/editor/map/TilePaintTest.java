package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The painting rules (F-056): cells a tool touches, and flip and rotation bits. */
class TilePaintTest {

    @Test
    void rectangleTakesAnyCornerOrderAndClipsToTheLayer() {
        assertThat(TilePaint.rectangle(2, 1, 1, 0, 4)).containsExactly(1, 2, 5, 6);
        assertThat(TilePaint.rectangle(-1, 0, 0, 0, 4)).as("left of the layer clipped").containsExactly(0);
        assertThat(TilePaint.rectangle(3, 0, 6, 0, 4)).as("right of the layer clipped").containsExactly(3);
        assertThat(TilePaint.rectangle(5, 0, 6, 0, 4)).isEmpty();
    }

    @Test
    void bucketFillsFourWaysAndStopsAtOtherTiles() {
        int[] gids = {
            1, 1, 2, 1,
            2, 1, 2, 1,
            1, 1, 2, 1,
        };
        assertThat(TilePaint.bucket(gids, 4, 3, 0, 0)).as("not through the diagonal at (0,2)")
                .containsExactly(0, 1, 5, 8, 9);
        assertThat(TilePaint.bucket(gids, 4, 3, 3, 1)).containsExactly(3, 7, 11);
        assertThat(TilePaint.bucket(gids, 4, 3, 4, 0)).as("outside").isEmpty();
    }

    @Test
    void bucketTreatsAFlippedTileAsAnotherTile() {
        int[] gids = {1, 1 | TilePaint.FLIP_H, 1};
        assertThat(TilePaint.bucket(gids, 3, 1, 0, 0)).containsExactly(0);
    }

    @Test
    void stampClipsAndSkipsEmptyBrushCells() {
        int[][] brush = {
            {5, 0},
            {6, 7},
        };
        TilePaint.Cells cells = TilePaint.stamp(brush, 2, 0, 3, 2);
        assertThat(cells.indices()).containsExactly(2, 5);
        assertThat(cells.gids()).containsExactly(5, 6);
    }

    @Test
    void flipsToggleTheirBitAndLeaveEmptyCellsAlone() {
        assertThat(TilePaint.flipH(3)).isEqualTo(3 | TilePaint.FLIP_H);
        assertThat(TilePaint.flipH(TilePaint.flipH(3))).isEqualTo(3);
        assertThat(TilePaint.flipV(3)).isEqualTo(3 | TilePaint.FLIP_V);
        assertThat(TilePaint.flipH(0)).isZero();
        assertThat(TilePaint.rotate(0)).isZero();
    }

    @Test
    void rotatingFollowsTiledAndFourTurnsAreTheIdentity() {
        int once = TilePaint.rotate(3);
        assertThat(once).as("90° clockwise is diagonal + horizontal flip").isEqualTo(3 | TilePaint.FLIP_D | TilePaint.FLIP_H);
        assertThat(TilePaint.rotate(TilePaint.rotate(once))).isEqualTo(3 | TilePaint.FLIP_D | TilePaint.FLIP_V);
        assertThat(TilePaint.rotate(TilePaint.rotate(3))).as("180° is both flips")
                .isEqualTo(3 | TilePaint.FLIP_H | TilePaint.FLIP_V);
        int gid = 9 | TilePaint.FLIP_V;
        assertThat(TilePaint.rotate(TilePaint.rotate(TilePaint.rotate(TilePaint.rotate(gid))))).isEqualTo(gid);
        assertThat(TilePaint.rotate(3) & TilePaint.GID_MASK).as("the tile id is kept").isEqualTo(3);
    }

    @Test
    void brushTransformsMoveCellsAndFlipTiles() {
        int[][] brush = {{1, 2}};
        assertThat(TilePaint.flipBrushH(brush)).isDeepEqualTo(
                new int[][] {{2 | TilePaint.FLIP_H, 1 | TilePaint.FLIP_H}});
        assertThat(TilePaint.flipBrushV(new int[][] {{1}, {2}})).isDeepEqualTo(
                new int[][] {{2 | TilePaint.FLIP_V}, {1 | TilePaint.FLIP_V}});
        assertThat(TilePaint.rotateBrush(brush)).isDeepEqualTo(
                new int[][] {{TilePaint.rotate(1)}, {TilePaint.rotate(2)}});
    }
}
