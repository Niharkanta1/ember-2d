package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Map tab's editing without the UI (F-056): tools, brush transforms, selection with copy, cut, paste and delete,
 * editor-only lock and visibility, read-only maps, undo per stroke and save.
 */
class MapEditorSessionTest {

    @TempDir
    Path temp;

    private MapEditorSession session;
    private MapDocument.TileLayerRef ground;

    @BeforeEach
    void open() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-map.tmx"),
                MapTestSupport.fixtures().resolve("test-tiles.png"), MapTestSupport.fixtures().resolve("test-sky.png"));
        session = MapEditorSession.open(temp.resolve("test-map.tmx"), null);
        session.layerPath("ground");
        ground = session.tileLayer();
    }

    private int gid(int x, int y) {
        return session.document().gid(ground, x, y);
    }

    @Test
    void opensEditableOnTheFirstTileLayer() throws IOException {
        MapEditorSession fresh = MapEditorSession.open(temp.resolve("test-map.tmx"), null);
        assertThat(fresh.readOnly()).isFalse();
        assertThat(fresh.layerPath()).isEqualTo("ground");
        assertThat(fresh.tool()).isEqualTo(MapEditorSession.Tool.BRUSH);
        assertThat(fresh.paintBlocked()).isNull();
    }

    @Test
    void oneStrokeIsOneUndoStep() {
        session.brush(new int[][] {{3}});
        session.beginStroke();
        session.brushAt(1, 1);
        session.brushAt(2, 1);
        session.brushAt(3, 1);
        session.endStroke();
        assertThat(gid(1, 1)).isEqualTo(3);
        assertThat(gid(3, 1)).isEqualTo(3);
        assertThat(session.dirty()).isTrue();
        assertThat(session.history().size()).isEqualTo(1);

        session.undo();
        assertThat(gid(1, 1)).isZero();
        assertThat(gid(3, 1)).isZero();
        assertThat(session.dirty()).isFalse();
        session.redo();
        assertThat(gid(2, 1)).isEqualTo(3);
    }

    @Test
    void eraserCoversTheBrushFootprint() {
        session.brush(new int[][] {{1, 1}});
        session.eraseAt(0, 5);
        assertThat(gid(0, 5)).isZero();
        assertThat(gid(1, 5)).isZero();
        assertThat(gid(2, 5)).isEqualTo(1);
        session.brush(null);
        session.eraseAt(2, 5);
        assertThat(gid(2, 5)).isZero();
        assertThat(gid(3, 5)).isEqualTo(1);
    }

    @Test
    void rectangleAndBucketRepeatTheBrush() {
        session.brush(new int[][] {{1, 2}});
        session.fillArea(new MapEditorSession.Area(5, 2, 1, 1));   // corners in any order
        assertThat(new int[] {gid(1, 1), gid(2, 1), gid(3, 1), gid(4, 1), gid(5, 1)}).containsExactly(1, 2, 1, 2, 1);
        assertThat(gid(1, 2)).isEqualTo(1);
        assertThat(session.history().size()).isEqualTo(1);

        session.brush(new int[][] {{4}});
        session.bucketAt(9, 2);   // the empty region around (9, 2), not across the filled rows or the tiles
        assertThat(gid(9, 2)).isEqualTo(4);
        assertThat(gid(0, 0)).as("tile 4 was already there").isEqualTo(4);
        assertThat(gid(3, 3)).as("other tiles stop the fill").isEqualTo(2);
        assertThat(gid(0, 5)).isEqualTo(1);
        session.undo();
        assertThat(gid(9, 2)).isZero();
    }

    @Test
    void pickerAndPaletteSetTheBrush() {
        session.pickAt(2, 3);
        assertThat(session.brush()).isEqualTo(new int[][] {{2}});
        session.pickAt(9, 0);
        assertThat(session.brush()).as("an empty cell clears the brush").isNull();

        MapDocument.Tileset tiles = session.document().tilesets().get(0);
        session.brushFromTileset(tiles, 3, 0, 1, 0);
        assertThat(session.brush()).isEqualTo(new int[][] {{2, 3, 4}});
    }

    @Test
    void flipAndRotateTheBrush() {
        session.brush(new int[][] {{1, 2}});
        session.flipBrushH();
        assertThat(session.brush()).isEqualTo(new int[][] {{2 | TilePaint.FLIP_H, 1 | TilePaint.FLIP_H}});
        session.brush(new int[][] {{1, 2}});
        session.rotateBrush();
        assertThat(session.brush()).hasDimensions(2, 1);
        session.brush(new int[][] {{1}, {2}});
        session.flipBrushV();
        assertThat(session.brush()[0][0]).isEqualTo(2 | TilePaint.FLIP_V);
    }

    @Test
    void copyCutPasteAndDeleteActOnTheSelection() {
        session.select(new MapEditorSession.Area(4, 3, 2, 3));
        assertThat(session.copy()).isTrue();
        assertThat(session.clipboard()).isEqualTo(new int[][] {{2, 2, 2}});

        session.tool(MapEditorSession.Tool.SELECT);
        assertThat(session.paste()).isTrue();
        assertThat(session.tool()).isEqualTo(MapEditorSession.Tool.BRUSH);
        session.brushAt(0, 1);
        assertThat(new int[] {gid(0, 1), gid(1, 1), gid(2, 1)}).containsExactly(2, 2, 2);

        session.select(new MapEditorSession.Area(0, 5, 1, 5));
        assertThat(session.cut()).isTrue();
        assertThat(session.clipboard()).isEqualTo(new int[][] {{1, 1}});
        assertThat(gid(0, 5)).isZero();
        session.select(new MapEditorSession.Area(2, 5, 2, 5));
        session.deleteSelection();
        assertThat(gid(2, 5)).isZero();
        assertThat(session.history().size()).isEqualTo(3);
    }

    @Test
    void lockedAndHiddenLayersAreNotPainted() {
        session.brush(new int[][] {{3}});
        session.setLocked("front", true);
        session.layerPath("front/leaves");
        assertThat(session.locked("front/leaves")).as("a locked group locks its layers").isTrue();
        assertThat(session.paintBlocked()).isEqualTo("layer locked");
        assertThat(session.brushAt(0, 0)).isFalse();

        session.layerPath("ground");
        session.setHidden("ground", true);
        assertThat(session.paintBlocked()).isEqualTo("layer hidden");
        assertThat(session.brushAt(0, 1)).isFalse();
        session.setHidden("ground", false);
        assertThat(session.brushAt(0, 1)).isTrue();

        session.layerPath("sky");
        assertThat(session.paintBlocked()).isEqualTo("not a tile layer");
    }

    @Test
    void editorOnlyStateFollowsRenamesAndIsNotSaved() throws IOException {
        session.setHidden("front", true);
        session.layerPath("front/leaves");
        session.record(session.layerOps().rename("front", "fg"));
        session.renamed("front", "fg");
        assertThat(session.hidden("fg/leaves")).isTrue();
        assertThat(session.layerPath()).isEqualTo("fg/leaves");
        session.save();
        assertThat(Files.readString(temp.resolve("test-map.tmx"))).contains("name=\"fg\"").doesNotContain("locked=");
    }

    @Test
    void readOnlyMapsCannotBeChanged() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("infinite.tmx"));
        MapEditorSession infinite = MapEditorSession.open(temp.resolve("infinite.tmx"), null);
        assertThat(infinite.readOnly()).isTrue();
        assertThat(infinite.readOnlyReasons()).anyMatch(r -> r.contains("infinite"));
        assertThat(infinite.paintBlocked()).isEqualTo("read-only");
    }

    @Test
    void demoMapsCanBeEditedButNeverSaved() throws IOException {
        Path file = temp.resolve("test-map.tmx");
        byte[] before = Files.readAllBytes(file);
        MapEditorSession demo = MapEditorSession.open(file, "Built-in demo: changes are never saved");
        demo.layerPath("ground");
        demo.brush(new int[][] {{3}});
        assertThat(demo.readOnly()).isFalse();
        assertThat(demo.brushAt(1, 1)).isTrue();
        assertThat(demo.document().gid(demo.tileLayer(), 1, 1)).isEqualTo(3);
        assertThat(demo.dirty()).isTrue();
        assertThat(demo.undo()).isTrue();
        assertThat(demo.redo()).isTrue();

        assertThatThrownBy(demo::save).isInstanceOf(IOException.class).hasMessageContaining("never saved");
        assertThat(Files.readAllBytes(file)).isEqualTo(before);
    }

    @Test
    void saveWritesTheMapAndClearsDirty() throws IOException {
        session.brush(new int[][] {{3}});
        session.brushAt(9, 0);
        session.save();
        assertThat(session.dirty()).isFalse();
        MapDocument reopened = MapDocument.load(temp.resolve("test-map.tmx"));
        assertThat(reopened.gid(MapDocumentRoundTripTest.layer(reopened, "ground"), 9, 0)).isEqualTo(3);
        assertThat(reopened.check().reasons()).isEmpty();
    }

    @Test
    void warnsWhenAChangedTilesetIsSharedByOtherMaps() throws IOException {
        Path maps = MapTestSupport.repoRoot().resolve("demos/demo-platformer/core/assets/maps");
        MapTestSupport.copyInto(temp, maps.resolve("level1.tmx"), maps.resolve("terrain.tsx"),
                maps.resolve("terrain.png"), maps.resolve("background.png"));
        Path other = temp.resolve("level2.tmx");
        Files.writeString(other, NewMap.tmx(new NewMap.NewMapSpec("level2", 4, 4, 16, 16, temp.resolve("terrain.tsx"),
                NewMap.LayerPreset.EMPTY), "terrain.tsx", 1));
        MapEditorSession level = MapEditorSession.open(temp.resolve("level1.tmx"), null);
        List<Path> gameMaps = MapFiles.maps(temp);
        assertThat(level.sharedTilesetWarnings(gameMaps)).as("nothing changed yet").isEmpty();

        MapDocument.Tileset terrain = level.document().tilesets().get(0);
        level.record(TilesetProperties.setFlag(level.document(), terrain, 5, TilesetProperties.SOLID, true));
        assertThat(level.sharedTilesetWarnings(gameMaps)).containsExactly("The tileset terrain.tsx is used by 2 maps");
        level.save();
        assertThat(Files.readString(temp.resolve("terrain.tsx"))).contains("<tile id=\"5\">");
    }
}
