package dev.ember2d.editor.autotile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * New tables, the game's table and tileset lists, the guessed tileset, the test pad, and the Autotile tab's
 * load / save / undo flow without UI (F-057).
 */
class AutotileFilesTest {

    @TempDir
    Path assets;

    @Test
    void createsAnEmptyTableTheParserReadsAndListsIt() throws IOException {
        Files.createDirectories(assets.resolve("maps"));
        Files.writeString(assets.resolve("maps/cave.tsx"), "<tileset name=\"cave\"/>");
        Files.writeString(assets.resolve("maps/other.tsx"), "<tileset name=\"other\"/>");
        assertThat(AutotileFiles.problems(assets, "Cave!", "wang16", "rock")).hasSize(1);
        assertThat(AutotileFiles.problems(assets, "cave", "hex", " ")).hasSize(2);
        Path table = AutotileFiles.create(assets, "cave", Masks.WANG16, " rock ");
        assertThat(table).isEqualTo(assets.resolve("tiles/cave.autotile.json").toAbsolutePath().normalize());
        assertThat(AutotileFiles.problems(assets, "cave", "wang16", "rock")).containsExactly(
                "tiles/cave.autotile.json already exists");
        assertThatThrownBy(() -> AutotileFiles.create(assets, "cave", Masks.WANG16, "rock"))
                .isInstanceOf(IOException.class);

        String text = Files.readString(table, StandardCharsets.UTF_8);
        assertThat(text).isEqualTo("{\n \"version\": 1,\n \"layout\": \"wang16\",\n \"terrain\": \"rock\",\n"
                + " \"tiles\": {}\n}\n");
        AutotileTableDocument doc = AutotileTableDocument.load(table);
        assertThat(doc.missingMasks()).hasSize(16);

        assertThat(AutotileFiles.tables(assets)).containsExactly(table);
        assertThat(AutotileFiles.id(table)).isEqualTo("cave");
        List<Path> tsx = AutotileFiles.tilesets(assets);
        assertThat(tsx).hasSize(2);
        assertThat(AutotileFiles.guessTileset(table, tsx)).isEqualTo(assets.resolve("maps/cave.tsx")
                .toAbsolutePath().normalize());
        assertThat(AutotileFiles.guessTileset(assets.resolve("tiles/grass.autotile.json"), tsx)).isNull();
    }

    @Test
    void theTabSavesUndoesAndWarnsLikeTheMapTab() throws IOException {
        Path table = AutotileFiles.create(assets, "cave", Masks.WANG16, "rock");
        AutotilePanel panel = AutotilePanel.open(table, null);
        assertThat(panel.readOnly()).isFalse();
        assertThat(panel.dirty()).isFalse();
        assertThat(panel.problems()).anyMatch(p -> p.contains("the game will refuse this table")
                && p.contains("16 mask(s) missing"));
        panel.requestSave();
        assertThat(panel.dirty()).as("nothing to save").isFalse();
        panel.dispose();

        AutotilePanel demo = AutotilePanel.open(AutotileTableDocumentTest.demoTable(),
                "Built-in demo: changes are never saved.");
        assertThat(demo.readOnly()).as("demo tables can be edited").isFalse();
        assertThat(demo.dirty()).isFalse();
        assertThat(demo.save()).as("but never saved").contains("never saved");
        assertThat(demo.problems()).isEmpty();
        demo.dispose();

        Path broken = assets.resolve("tiles/broken.autotile.json");
        Files.writeString(broken, "{\n \"layout\": \n");
        AutotilePanel bad = AutotilePanel.open(broken, null);
        assertThat(bad.readOnly()).isTrue();
        assertThat(bad.dirty()).isFalse();
        assertThat(bad.problems()).singleElement().asString().contains("broken.autotile.json");
        assertThat(bad.canUndo()).isFalse();
        bad.dispose();
    }

    @Test
    void variantAndWeightEdits() {
        AutotileTableDocument d = AutotileTableDocument.create(Masks.WANG16, "rock", "t")
                .withVariant(15, 3).withVariant(15, 4).withVariant(15, 3);
        assertThat(d.tiles(15)).containsExactly(new WeightedTile(3, 1f), new WeightedTile(4, 1f));
        d = d.withWeight(15, 1, 0f);
        assertThat(d.tiles(15).get(1).weight()).as("at least 0.01").isEqualTo(0.01f);
        d = d.withWeight(15, 0, 3f).withWeight(15, 9, 2f);
        assertThat(d.tiles(15)).containsExactly(new WeightedTile(3, 3f), new WeightedTile(4, 0.01f));
        assertThat(d.toJson()).contains("\"weights\": [3, 0.01]");
        d = d.withoutVariant(15, 0);
        assertThat(d.toJson()).contains("\"15\": {").contains("\"tiles\": [4]");
        assertThat(d.withWeight(15, 0, 1f).toJson()).contains("\"15\": 4");
    }

    @Test
    void theTestPadPaintsWhatTheRuntimePaints() throws IOException {
        AutotileTableDocument doc = AutotileTableDocument.load(AutotileTableDocumentTest.demoTable());
        TerrainPainter painter = doc.painter();
        TestPad pad = new TestPad();
        int[] tiles = pad.paint(painter);
        TerrainPainter again = TerrainPainter.fromBitmaskTable(new JsonReader().parse(doc.toJson()), "again");
        int[] terrain = new int[TestPad.WIDTH * TestPad.HEIGHT];
        for (int y = 0; y < TestPad.HEIGHT; y++) {
            for (int x = 0; x < TestPad.WIDTH; x++) {
                terrain[(TestPad.HEIGHT - 1 - y) * TestPad.WIDTH + x] = pad.on(x, y) ? 1 : 0;
            }
        }
        int[] out = new int[terrain.length];
        again.paint(terrain, TestPad.WIDTH, TestPad.HEIGHT, 1, out, new dev.ember2d.kit.procgen.RandomXS(TestPad.SEED));
        for (int y = 0; y < TestPad.HEIGHT; y++) {
            for (int x = 0; x < TestPad.WIDTH; x++) {
                int expected = out[(TestPad.HEIGHT - 1 - y) * TestPad.WIDTH + x] - 1;
                assertThat(tiles[y * TestPad.WIDTH + x]).as("cell " + x + ", " + y).isEqualTo(expected);
            }
        }
        assertThat(pad.on(3, 2)).isTrue();
        assertThat(tiles[2 * TestPad.WIDTH + 3]).as("top-left corner: E and S neighbours, wang16 mask 6")
                .isEqualTo(doc.tiles(6).get(0).tile());
        int v = pad.version();
        assertThat(pad.set(0, 0, true)).isTrue();
        assertThat(pad.set(0, 0, true)).isFalse();
        assertThat(pad.version()).isEqualTo(v + 1);
        pad.clear();
        assertThat(pad.paint(painter)).containsOnly(-1);
    }
}
