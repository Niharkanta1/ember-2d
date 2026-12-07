package dev.ember2d.editor.map;

import static dev.ember2d.editor.map.MapDocumentRoundTripTest.layer;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Undo/redo for maps (F-056): one stroke is one step, the 100-step limit, and the saved marker. */
class MapHistoryTest {

    @TempDir
    Path temp;

    private MapDocument doc;
    private MapDocument.TileLayerRef ground;
    private final MapHistory history = new MapHistory();

    @BeforeEach
    void open() throws IOException {
        Path file = temp.resolve("test-map.tmx");
        Files.copy(MapTestSupport.fixtures().resolve("test-map.tmx"), file);
        doc = MapDocument.load(file);
        ground = layer(doc, "ground");
    }

    private void paint(int x, int y, int gid, String stroke) {
        history.record(doc.setTiles(ground, new int[] {y * 10 + x}, new int[] {gid}, "Paint"), stroke);
    }

    @Test
    void aStrokeIsOneStepKeepingEachCellsFirstOldValue() {
        paint(1, 1, 2, "s1");
        paint(2, 1, 2, "s1");
        paint(1, 1, 3, "s1");   // the same cell again
        assertThat(history.size()).isEqualTo(1);

        assertThat(history.undo(doc)).isTrue();
        assertThat(doc.gid(ground, 1, 1)).isZero();
        assertThat(doc.gid(ground, 2, 1)).isZero();
        assertThat(history.redo(doc)).isTrue();
        assertThat(doc.gid(ground, 1, 1)).isEqualTo(3);
        assertThat(doc.gid(ground, 2, 1)).isEqualTo(2);
    }

    @Test
    void endingAStrokeStartsANewStep() {
        paint(1, 1, 2, "s1");
        history.endStroke();
        paint(2, 1, 2, "s1");
        assertThat(history.size()).isEqualTo(2);
        history.undo(doc);
        assertThat(doc.gid(ground, 1, 1)).isEqualTo(2);
        assertThat(doc.gid(ground, 2, 1)).isZero();
    }

    @Test
    void paintingTheSameTileRecordsNothing() {
        paint(0, 0, doc.gid(ground, 0, 0), "s1");
        assertThat(history.canUndo()).isFalse();
    }

    @Test
    void atMostOneHundredStepsAreKept() {
        for (int i = 0; i < 120; i++) {
            paint(i % 10, 1 + (i / 10) % 2, 2 + (i / 20) % 2, null);   // every call changes its cell
        }
        assertThat(history.size()).isEqualTo(MapHistory.LIMIT);
    }

    @Test
    void dirtyFollowsTheSavedState() {
        assertThat(history.dirty()).isFalse();
        paint(1, 1, 2, null);
        assertThat(history.dirty()).isTrue();
        history.markSaved();
        assertThat(history.dirty()).isFalse();
        paint(2, 1, 2, null);
        assertThat(history.dirty()).isTrue();
        history.undo(doc);
        assertThat(history.dirty()).as("back at the saved state").isFalse();
        history.undo(doc);
        assertThat(history.dirty()).isTrue();
        history.redo(doc);
        assertThat(history.dirty()).isFalse();
    }

    @Test
    void layerChangesUndoAndRedoWithTileChanges() {
        String original = doc.serializeMap(false);
        paint(1, 1, 2, null);
        history.record(new LayerOps(doc).rename("ground", "floor"), null);
        assertThat(doc.layer("floor")).isNotNull();
        history.undo(doc);
        assertThat(doc.layer("ground")).isNotNull();
        assertThat(doc.layer("floor")).isNull();
        history.undo(doc);
        assertThat(doc.serializeMap(false)).isEqualTo(original);
        history.redo(doc);
        history.redo(doc);
        assertThat(doc.gid(layer(doc, "floor"), 1, 1)).as("the grid is kept across the layer change").isEqualTo(2);
    }
}
