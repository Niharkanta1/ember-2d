package dev.ember2d.editor.autotile;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The editor's bitmask table (F-057): lossless F-040 files, edits, missing masks, warnings and parser problems. */
class AutotileTableDocumentTest {

    @TempDir
    Path temp;

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        return p;
    }

    static Path demoTable() {
        return repoRoot().resolve("demos/demo-procgen/core/assets/tiles/grass.autotile.json");
    }

    private static final String FORMS = "{\n \"version\": 1,\n \"layout\": \"wang16\",\n \"terrain\": \"rock\",\n"
            + " \"fill\": 6,\n \"author\": \"me\",\n \"tiles\": {\n  \"0\": 6,\n  \"1\": 50,\n  \"5\": [28, 29],\n"
            + "  \"15\": {\"tiles\": [29, 31], \"weights\": [3, 1], \"note\": \"x\"}\n }\n}\n";

    @Test
    void theDemoTableRoundTripsByteForByte() throws IOException {
        String text = Files.readString(demoTable(), StandardCharsets.UTF_8);
        AutotileTableDocument doc = AutotileTableDocument.load(demoTable());
        assertThat(doc.toJson()).isEqualTo(text);
        assertThat(doc.problems()).isEmpty();
        assertThat(doc.missingMasks()).isEmpty();
        assertThat(doc.painter()).isNotNull();
        Path copy = temp.resolve("grass.autotile.json");
        doc.save(copy);
        assertThat(Files.readAllBytes(copy)).isEqualTo(Files.readAllBytes(demoTable()));
    }

    @Test
    void crlfFilesKeepTheirLineEndings() throws IOException {
        String crlf = Files.readString(demoTable(), StandardCharsets.UTF_8).replace("\n", "\r\n");
        AutotileTableDocument doc = AutotileTableDocument.parse(crlf, "crlf.autotile.json");
        assertThat(doc.toJson()).isEqualTo(crlf);
        assertThat(doc.withTiles(3, List.of(new WeightedTile(9, 1f))).toJson()).contains("\"3\": 9,\r\n");
    }

    @Test
    void readsAllThreeValueForms() throws IOException {
        AutotileTableDocument doc = AutotileTableDocument.parse(FORMS, "forms");
        assertThat(doc.fill()).isEqualTo(6);
        assertThat(doc.tiles(0)).containsExactly(new WeightedTile(6, 1f));
        assertThat(doc.tiles(5)).containsExactly(new WeightedTile(28, 1f), new WeightedTile(29, 1f));
        assertThat(doc.tiles(15)).containsExactly(new WeightedTile(29, 3f), new WeightedTile(31, 1f));
        assertThat(doc.tiles(7)).isEmpty();
        assertThat(doc.assignedMasks()).containsExactly(0, 1, 5, 15);
        assertThat(doc.allTiles()).containsExactlyInAnyOrder(6, 50, 28, 29, 31);
    }

    @Test
    void editsWriteTheSimplestFormAndKeepOtherEntries() throws IOException {
        AutotileTableDocument doc = AutotileTableDocument.parse(FORMS, "forms");
        AutotileTableDocument edited = doc
                .withTiles(3, List.of(new WeightedTile(40, 1f)))
                .withTiles(7, List.of(new WeightedTile(41, 1f), new WeightedTile(42, 1f)))
                .withTiles(9, List.of(new WeightedTile(43, 2.5f), new WeightedTile(44, 1f)));
        String json = edited.toJson();
        assertThat(json).contains("\"3\": 40").contains("\"7\": [41, 42]")
                .contains("\"tiles\": [43, 44]").contains("\"weights\": [2.5, 1]");
        assertThat(json).as("untouched entries keep their form and unknown keys").contains("\"5\": [28, 29]")
                .contains("\"note\": \"x\"").contains("\"author\": \"me\"");
        assertThat(json.indexOf("\"3\":")).as("mask order").isBetween(json.indexOf("\"1\":"), json.indexOf("\"5\":"));
        assertThat(edited.tiles(9)).containsExactly(new WeightedTile(43, 2.5f), new WeightedTile(44, 1f));
        assertThat(doc.tiles(3)).as("immutable").isEmpty();
        assertThat(edited.withTiles(3, List.of()).tiles(3)).isEmpty();
        assertThat(doc.withTiles(5, doc.tiles(5)).toJson()).as("same tiles: unchanged").isEqualTo(doc.toJson());
        AutotileTableDocument reread = AutotileTableDocument.parse(json, "again");
        assertThat(reread.toJson()).isEqualTo(json);
        assertThat(new JsonReader().parse(json).get("tiles").get("7").isArray()).isTrue();
    }

    @Test
    void unknownKeysAreKeptAndWarnedAbout() throws IOException {
        AutotileTableDocument doc = AutotileTableDocument.parse(FORMS, "forms");
        assertThat(doc.warnings(-1)).anyMatch(w -> w.contains("\"author\" is not used by the runtime"))
                .anyMatch(w -> w.contains("mask 15: \"note\" is not used by the runtime"));
        assertThat(doc.withTerrain("stone").toJson()).contains("\"author\": \"me\"");
        assertThat(doc.problems()).as("the runtime ignores them").isEmpty();
    }

    @Test
    void warnsAboutIdsOutsideTheTilesetAndMismatchedWeights() throws IOException {
        String text = "{\"version\": 2, \"layout\": \"wang16\", \"terrain\": \"rock\", \"fill\": 70, \"tiles\": "
                + "{\"0\": 3, \"1\": 64, \"2\": {\"tiles\": [1, 2], \"weights\": [1]}}}";
        AutotileTableDocument doc = AutotileTableDocument.parse(text, "w");
        assertThat(doc.warnings(64)).contains("version should be 1",
                "mask 1: tile 64 is outside the tileset (64 tiles)",
                "mask 2: 1 weights for 2 tiles", "fill 70 is outside the tileset (64 tiles)");
        assertThat(doc.maskWarnings(1, 64)).hasSize(1);
        assertThat(doc.maskWarnings(0, 64)).isEmpty();
        assertThat(doc.warnings(-1)).noneMatch(w -> w.contains("outside"));
    }

    @Test
    void missingMasksForBothLayouts() {
        AutotileTableDocument wang = AutotileTableDocument.create(Masks.WANG16, "rock", "new");
        assertThat(wang.missingMasks()).hasSize(16);
        AutotileTableDocument blob = AutotileTableDocument.create(Masks.BLOB47, "rock", "new");
        assertThat(blob.missingMasks()).hasSize(47);
        blob = blob.withTiles(255, List.of(new WeightedTile(1, 1f)));
        assertThat(blob.missingMasks()).hasSize(46).doesNotContain(255);
    }

    @Test
    void changingTheLayoutKeepsTheSharedMasks() {
        AutotileTableDocument doc = AutotileTableDocument.create(Masks.WANG16, "rock", "new")
                .withTiles(1, List.of(new WeightedTile(4, 1f)))
                .withTiles(2, List.of(new WeightedTile(5, 1f)))
                .withTiles(5, List.of(new WeightedTile(6, 1f)));
        AutotileTableDocument blob = doc.withLayout(Masks.BLOB47);
        assertThat(blob.layout()).isEqualTo(Masks.BLOB47);
        assertThat(blob.tiles(1)).containsExactly(new WeightedTile(4, 1f));
        assertThat(blob.tiles(5)).containsExactly(new WeightedTile(6, 1f));
        assertThat(blob.tiles(2)).as("NE alone is not a blob47 mask").isEmpty();
        assertThat(doc.withLayout(Masks.WANG16)).isSameAs(doc);
    }

    @Test
    void theParserReportsMissingMasksUntilThereIsAFill() {
        AutotileTableDocument doc = AutotileTableDocument.create(Masks.WANG16, "rock", "cave.autotile.json");
        for (int m = 0; m < 16; m++) {
            if (m != 5 && m != 7 && m != 13) {
                doc = doc.withTiles(m, List.of(new WeightedTile(m, 1f)));
            }
        }
        assertThat(doc.missingMasks()).containsExactly(5, 7, 13);
        assertThat(doc.problems()).anyMatch(p -> p.contains("tiles: 3 mask(s) missing and no \"fill\": [5, 7, 13]"));
        assertThat(doc.painter()).isNull();
        AutotileTableDocument filled = doc.withFill(0);
        assertThat(filled.problems()).isEmpty();
        assertThat(filled.painter()).isNotNull();
        String json = filled.toJson();
        assertThat(json.indexOf("\"fill\"")).as("fill before tiles, as F-040 writes it")
                .isLessThan(json.indexOf("\"tiles\""));
        assertThat(filled.withFill(null).fill()).isNull();
    }

    @Test
    void everyTableTheEditorCallsValidTheRuntimeAccepts() throws IOException {
        List<AutotileTableDocument> docs = new ArrayList<>();
        docs.add(AutotileTableDocument.parse(FORMS, "forms"));
        docs.add(AutotileTableDocument.load(demoTable()));
        docs.add(AutotileTableDocument.create(Masks.BLOB47, "wall", "b").withFill(3));
        for (AutotileTableDocument d : docs) {
            assertThat(d.problems()).isEmpty();
            TerrainPainter.fromBitmaskTable(new JsonReader().parse(d.toJson()), "check");
        }
    }

    @Test
    void brokenFilesFailToLoadWithTheLine() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> AutotileTableDocument.parse("{\n \"a\": ,\n}", "bad"))
                .isInstanceOf(IOException.class).hasMessageContaining("bad");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> AutotileTableDocument.parse("[1]", "arr"))
                .isInstanceOf(IOException.class).hasMessageContaining("JSON object");
    }

    @Test
    void weightsAreWrittenWithoutTrailingZeros() {
        assertThat(AutotileTableDocument.format(3f)).isEqualTo("3");
        assertThat(AutotileTableDocument.format(0.25f)).isEqualTo("0.25");
    }
}
