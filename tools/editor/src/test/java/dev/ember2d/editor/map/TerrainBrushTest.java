package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.autotile.AutotileTableDocument;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.editor.autotile.Masks;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The terrain brush (F-057): without variants it gives exactly the gids of whole-grid {@code TerrainPainter.paint};
 * with variants each cell keeps one of its mask's variants whatever the stroke order; foreign tiles stay; a stroke is
 * one undo step.
 */
class TerrainBrushTest {

    private static final int W = 12;
    private static final int H = 8;

    @TempDir
    Path temp;

    /** Mask m gets tile 16 + its index in the layout (local ids), so the tile names its mask. */
    private static AutotileTableDocument table(String layout) {
        AutotileTableDocument t = AutotileTableDocument.create(layout, "rock", "t.autotile.json");
        int[] masks = Masks.of(layout);
        for (int i = 0; i < masks.length; i++) {
            t = t.withTiles(masks[i], List.of(new WeightedTile(Math.min(63, 16 + i), 1f)));
        }
        return t;
    }

    private MapDocument emptyMap(String name) throws IOException {
        Path dir = Files.createDirectories(temp.resolve(name));
        return MapDocument.load(AutotileFixture.write(dir, W, H, AutotileFixture.layers("ground", new int[W * H])));
    }

    /** What whole-grid painting gives for the brush's terrain grid, rows from the top. */
    private static int[] wholeGrid(TerrainBrush brush, TerrainPainter painter) {
        int[] terrain = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                terrain[(H - 1 - y) * W + x] = brush.terrainAt(x, y) == 1 ? 1 : 0;
            }
        }
        int[] out = new int[W * H];
        painter.paint(terrain, W, H, 1, out, new RandomXS(1));
        int[] top = new int[W * H];
        for (int y = 0; y < H; y++) {
            System.arraycopy(out, (H - 1 - y) * W, top, y * W, W);
        }
        return top;
    }

    @ParameterizedTest
    @ValueSource(strings = {"wang16", "blob47"})
    void randomStrokesEqualWholeGridPaint(String layout) throws IOException {
        AutotileTableDocument table = table(layout);
        MapDocument doc = emptyMap(layout);
        MapDocument.TileLayerRef ground = AutotileFixture.layer(doc, "ground");
        TerrainBrush brush = new TerrainBrush(doc, ground, table, 1);
        Random random = new Random(11);
        for (int i = 0; i < 400; i++) {
            brush.paint(random.nextInt(W), random.nextInt(H), random.nextInt(100) < 65, "Paint terrain");
            if (i % 50 == 49) {
                assertThat(doc.gids(ground)).as("after " + (i + 1) + " cells")
                        .isEqualTo(wholeGrid(brush, table.painter()));
            }
        }
        assertThat(doc.gids(ground)).isEqualTo(wholeGrid(brush, table.painter()));
    }

    @Test
    void variantsAreStableUnderRepeatedAndReorderedStrokes() throws IOException {
        AutotileTableDocument table = table(Masks.WANG16)
                .withTiles(15, List.of(new WeightedTile(40, 3f), new WeightedTile(41, 1f), new WeightedTile(42, 1f)))
                .withTiles(5, List.of(new WeightedTile(43, 1f), new WeightedTile(44, 1f)));
        List<int[]> cells = new ArrayList<>();
        for (int y = 1; y < 7; y++) {
            for (int x = 2; x < 10; x++) {
                if ((x * 7 + y * 3) % 5 != 0) {
                    cells.add(new int[] {x, y});
                }
            }
        }
        MapDocument a = emptyMap("a");
        TerrainBrush ba = new TerrainBrush(a, AutotileFixture.layer(a, "ground"), table, 1);
        for (int[] c : cells) {
            ba.paint(c[0], c[1], true, "Paint terrain");
        }
        List<int[]> shuffled = new ArrayList<>(cells);
        Collections.shuffle(shuffled, new Random(3));
        shuffled.addAll(cells.subList(0, 10));
        MapDocument b = emptyMap("b");
        TerrainBrush bb = new TerrainBrush(b, AutotileFixture.layer(b, "ground"), table, 1);
        for (int[] c : shuffled) {
            bb.paint(c[0], c[1], true, "Paint terrain");
        }
        int[] ga = a.gids(AutotileFixture.layer(a, "ground"));
        assertThat(b.gids(AutotileFixture.layer(b, "ground"))).isEqualTo(ga);

        boolean sawVariant = false;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if (ba.terrainAt(x, y) != 1) {
                    continue;
                }
                int mask = 0;
                int[][] d = {{0, -1, 1}, {1, 0, 2}, {0, 1, 4}, {-1, 0, 8}};
                for (int[] dd : d) {
                    int nx = x + dd[0];
                    int ny = y + dd[1];
                    boolean same = nx < 0 || ny < 0 || nx >= W || ny >= H || ba.terrainAt(nx, ny) == 1;
                    mask |= same ? dd[2] : 0;
                }
                int local = ga[y * W + x] - 1;
                assertThat(table.tiles(mask).stream().map(WeightedTile::tile)).as("cell " + x + ", " + y)
                        .contains(local);
                sawVariant |= local == 41 || local == 42 || local == 44;
            }
        }
        assertThat(sawVariant).as("the fixture uses more than the first variant").isTrue();
    }

    @Test
    void foreignTilesAreKept() throws IOException {
        AutotileTableDocument table = table(Masks.WANG16);
        MapDocument doc = emptyMap("foreign");
        MapDocument.TileLayerRef ground = AutotileFixture.layer(doc, "ground");
        doc.setTiles(ground, new int[] {4 * W + 5}, new int[] {AutotileFixture.FOREIGN}, "setup");
        TerrainBrush brush = new TerrainBrush(doc, ground, table, 1);
        assertThat(brush.terrainAt(5, 4)).isEqualTo(TerrainBrush.FOREIGN);
        brush.paint(4, 4, true, "Paint terrain");
        brush.paint(6, 4, true, "Paint terrain");
        brush.paint(5, 3, true, "Paint terrain");
        assertThat(doc.gid(ground, 5, 4)).isEqualTo(AutotileFixture.FOREIGN);
        // (4, 4) has no same-terrain neighbour: the foreign cell does not count; outside cells do not exist here
        assertThat(doc.gid(ground, 4, 4) - 1).isEqualTo(16);
        brush.paint(5, 4, false, "Erase terrain");
        assertThat(doc.gid(ground, 5, 4)).as("turning off a foreign cell does nothing")
                .isEqualTo(AutotileFixture.FOREIGN);
        brush.paint(5, 4, true, "Paint terrain");
        assertThat(brush.terrainAt(5, 4)).isEqualTo(1);
        assertThat(doc.gid(ground, 5, 4) - 1).as("N, E and W neighbours").isEqualTo(16 + (1 | 2 | 8));
        assertThat(doc.gid(ground, 4, 4) - 1).as("re-shaped: E").isEqualTo(16 + 2);
    }

    @Test
    void aStrokeIsOneUndoStep() throws IOException {
        Path dir = Files.createDirectories(temp.resolve("undo"));
        int[] start = new int[W * H];
        start[0] = AutotileFixture.FOREIGN;
        Path map = AutotileFixture.write(dir, W, H, AutotileFixture.layers("ground", start));
        MapEditorSession session = MapEditorSession.open(map, null);
        session.layerPath("ground");
        session.terrainTable(table(Masks.WANG16), 1);
        session.tool(MapEditorSession.Tool.TERRAIN);
        MapDocument.TileLayerRef ground = session.tileLayer();
        int[] before = session.document().gids(ground);

        session.beginStroke();
        for (int x = 2; x < 9; x++) {
            assertThat(session.terrainAt(x, 3, true)).isTrue();
        }
        session.endStroke();
        int[] painted = session.document().gids(ground);
        session.beginStroke();
        session.terrainAt(5, 3, false);
        session.endStroke();
        assertThat(session.history().size()).isEqualTo(2);
        assertThat(session.document().gid(ground, 5, 3)).isZero();

        session.undo();
        assertThat(session.document().gids(ground)).isEqualTo(painted);
        assertThat(session.terrainBrush().terrainAt(5, 3)).as("the grid follows undo").isEqualTo(1);
        session.undo();
        assertThat(session.document().gids(ground)).isEqualTo(before);
        assertThat(session.terrainBrush().terrainAt(5, 3)).isZero();
        session.redo();
        assertThat(session.document().gids(ground)).isEqualTo(painted);

        session.layerPath("missing");
        assertThat(session.terrainAt(1, 1, true)).as("no brush on another layer").isFalse();
    }

    @Test
    void seedsDifferPerCellAndAreStable() {
        long a = TerrainBrush.seed("map.tmx", "ground", 1, 2);
        assertThat(TerrainBrush.seed("map.tmx", "ground", 1, 2)).isEqualTo(a);
        assertThat(TerrainBrush.seed("map.tmx", "ground", 2, 1)).isNotEqualTo(a);
        assertThat(TerrainBrush.seed("map.tmx", "walls", 1, 2)).isNotEqualTo(a);
    }

    @Test
    void aTableTheRuntimeRejectsIsRefused() throws IOException {
        MapDocument doc = emptyMap("refused");
        AutotileTableDocument broken = AutotileTableDocument.create(Masks.WANG16, "rock", "t");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> new TerrainBrush(doc, AutotileFixture.layer(doc, "ground"), broken, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("refuse");
    }
}
