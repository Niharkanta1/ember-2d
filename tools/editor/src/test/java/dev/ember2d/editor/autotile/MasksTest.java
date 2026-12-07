package dev.ember2d.editor.autotile;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The editor's copy of the F-040 mask rules agrees with the runtime parser and painter. */
class MasksTest {

    private static AutotileTableDocument full(String layout) {
        AutotileTableDocument doc = AutotileTableDocument.create(layout, "rock", "full");
        int[] masks = Masks.of(layout);
        for (int i = 0; i < masks.length; i++) {
            doc = doc.withTiles(masks[i], List.of(new WeightedTile(i, 1f)));
        }
        return doc;
    }

    @ParameterizedTest
    @ValueSource(strings = {"wang16", "blob47"})
    void aTableWithEveryEditorMaskIsAcceptedWithoutFill(String layout) {
        assertThat(Masks.of(layout)).hasSize(layout.equals("wang16") ? 16 : 47).isSorted();
        assertThat(full(layout).problems()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"wang16", "blob47"})
    void removingAnyMaskMakesTheParserReportExactlyThatMask(String layout) {
        AutotileTableDocument doc = full(layout);
        for (int m : Masks.of(layout)) {
            List<String> problems = doc.withTiles(m, List.of()).problems();
            assertThat(problems).as("mask " + m)
                    .containsExactly("tiles: 1 mask(s) missing and no \"fill\": [" + m + "]");
        }
    }

    @Test
    void reduceAgreesWithThePainter() {
        int[] masks = Masks.of(Masks.BLOB47);
        AutotileTableDocument doc = full(Masks.BLOB47).withFill(99);
        TerrainPainter painter = TerrainPainter.fromBitmaskTable(new JsonReader().parse(doc.toJson()), "blob");
        Random random = new Random(7);
        int w = 20;
        int h = 14;
        for (int round = 0; round < 50; round++) {
            int[] terrain = new int[w * h];
            for (int i = 0; i < terrain.length; i++) {
                terrain[i] = random.nextInt(100) < 55 ? 1 : 0;
            }
            int[] out = new int[w * h];
            painter.paint(terrain, w, h, 1, out, new RandomXS(round));
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    if (terrain[i] != 1) {
                        assertThat(out[i]).isZero();
                        continue;
                    }
                    assertThat(out[i]).as("never the fill").isNotEqualTo(99 + 1);
                    int raw = 0;
                    int[][] d = {{0, 1}, {1, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, -1}, {-1, 0}, {-1, 1}};
                    for (int k = 0; k < 8; k++) {
                        int nx = x + d[k][0];
                        int ny = y + d[k][1];
                        boolean same = nx < 0 || ny < 0 || nx >= w || ny >= h || terrain[ny * w + nx] == 1;
                        raw |= same ? 1 << k : 0;
                    }
                    assertThat(masks[out[i] - 1]).isEqualTo(Masks.reduce(raw));
                }
            }
        }
    }

    @Test
    void picturesShowTheSameTerrainNeighbours() {
        boolean[][] p = Masks.picture(Masks.WANG16, 1 | 4);
        assertThat(p[0]).containsExactly(false, true, false);
        assertThat(p[1]).containsExactly(false, true, false);
        assertThat(p[2]).containsExactly(false, true, false);
        p = Masks.picture(Masks.WANG16, 2 | 8);
        assertThat(p[1]).containsExactly(true, true, true);
        p = Masks.picture(Masks.BLOB47, 255);
        for (boolean[] row : p) {
            assertThat(row).containsExactly(true, true, true);
        }
        p = Masks.picture(Masks.BLOB47, 1 | 2 | 4);
        assertThat(p[0]).containsExactly(false, true, true);
        assertThat(p[1]).containsExactly(false, true, true);
        assertThat(p[2]).containsExactly(false, false, false);
        assertThat(Masks.reduce(2)).isZero();
        assertThat(Masks.reduce(1 | 2 | 4)).isEqualTo(7);
        assertThat(Masks.of("other")).isEmpty();
    }
}
