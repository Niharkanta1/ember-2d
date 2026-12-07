package dev.ember2d.editor.map;

import static dev.ember2d.editor.map.MapDocumentRoundTripTest.layer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.MapLayer;
import dev.ember2d.editor.map.MapDocument.LayerInfo;
import dev.ember2d.editor.map.MapDocument.LayerKind;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Layer edits (F-056): moves within and across groups, render layer inheritance, Tiled's defaults removed, adding,
 * duplicating and removing layers; each change undoes in one step and the saved file loads in the runtime.
 */
class LayerOpsTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private MapDocument open(String name) throws IOException {
        Path file = temp.resolve(name);
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve(name));
        if (!Files.exists(temp.resolve("test-tiles.png"))) {
            MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"),
                    MapTestSupport.fixtures().resolve("test-sky.png"));
        }
        return MapDocument.load(file);
    }

    private static List<String> paths(MapDocument doc) {
        return doc.layers().stream().map(LayerInfo::path).toList();
    }

    private static LayerInfo info(MapDocument doc, String path) {
        return doc.layers().stream().filter(l -> l.path().equals(path)).findFirst().orElseThrow();
    }

    private static Path save(MapDocument doc) throws IOException {
        for (var e : doc.write().entrySet()) {
            Files.write(e.getKey(), e.getValue());
        }
        doc.markSaved();
        return doc.file();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void movesWithinAndAcrossGroupsKeepIdsAndUndoInOneStep(String name) throws IOException {
        MapDocument doc = open(name);
        LayerOps ops = new LayerOps(doc);
        String before = doc.serializeMap(false);
        int leavesId = info(doc, "front/leaves").id();

        MapDocument.Change out = ops.move("front/leaves", "", 0);
        assertThat(paths(doc)).startsWith("leaves", "sky", "ground");
        assertThat(info(doc, "leaves").id()).isEqualTo(leavesId);
        assertThat(info(doc, "leaves").effectiveRenderLayer()).as("no longer inherits foreground").isEqualTo("world");

        MapDocument.Change in = ops.move("ground", "front", 0);
        assertThat(paths(doc)).contains("front/ground");
        assertThat(info(doc, "front/ground").effectiveRenderLayer()).isEqualTo("foreground");

        in.apply(doc, true);
        out.apply(doc, true);
        assertThat(doc.serializeMap(false)).isEqualTo(before);
        assertThat(doc.check().safe()).isTrue();
    }

    @Test
    void aGroupCannotMoveIntoItself() throws IOException {
        LayerOps ops = new LayerOps(open("test-map.tmx"));
        assertThatThrownBy(() -> ops.move("front", "front", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void renderLayerEqualToTheInheritedValueIsRemoved(String name) throws IOException {
        MapDocument doc = open(name);
        LayerOps ops = new LayerOps(doc);
        ops.setRenderLayer("front/leaves", "world");
        assertThat(info(doc, "front/leaves").renderLayer()).isEqualTo("world");
        ops.setRenderLayer("front/leaves", "foreground");
        assertThat(info(doc, "front/leaves").renderLayer()).as("the group's value").isNull();
        ops.setRenderLayer("ground", "world");
        assertThat(info(doc, "ground").renderLayer()).as("the default").isNull();
        ops.setRenderLayer("ground", "background");
        assertThat(info(doc, "ground").effectiveRenderLayer()).isEqualTo("background");
        assertThat(MapDocument.load(save(doc)).check().reasons()).as("the saved file passes the gate").isEmpty();
    }

    @Test
    void attributesAreWrittenAsTiledWritesThem() throws IOException {
        MapDocument doc = open("test-map.tmx");
        LayerOps ops = new LayerOps(doc);
        ops.setParallax("ground", 0.5f, 0.25f);
        ops.setOffset("ground", 4f, 0f);
        ops.setOpacity("ground", 0.75f);
        ops.setTint("ground", "#FF8000");
        String text = doc.serializeMap(false);
        assertThat(text).contains("<layer id=\"2\" name=\"ground\" width=\"10\" height=\"6\" opacity=\"0.75\" "
                + "tintcolor=\"#ff8000\" offsetx=\"4\" parallaxx=\"0.5\" parallaxy=\"0.25\">");

        ops.setParallax("ground", 1f, 1f);
        ops.setOffset("ground", 0f, 0f);
        ops.setOpacity("ground", 1f);
        ops.setTint("ground", null);
        assertThat(doc.serializeMap(false)).contains("<layer id=\"2\" name=\"ground\" width=\"10\" height=\"6\">");
        assertThat(info(doc, "sky").parallaxX()).isEqualTo(0.5f);
    }

    @Test
    void tmjKeepsOpacityAndDropsDefaultParallax() throws IOException {
        MapDocument doc = open("test-map.tmj");
        LayerOps ops = new LayerOps(doc);
        ops.setParallax("ground", 0.5f, 0.5f);
        assertThat(info(doc, "ground").parallaxX()).isEqualTo(0.5f);
        ops.setParallax("ground", 1f, 1f);
        ops.setOpacity("ground", 1f);
        String text = doc.serializeMap(false);
        assertThat(info(doc, "ground").opacity()).isEqualTo(1f);
        assertThat(text).contains("\"opacity\": 1");
        assertThat(doc.check().safe()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-map.tmx", "test-map.tmj"})
    void addDuplicateRenameAndRemove(String name) throws IOException {
        MapDocument doc = open(name);
        LayerOps ops = new LayerOps(doc);
        String before = doc.serializeMap(false);

        MapDocument.Change add = ops.add("", 2, "decor", LayerKind.TILES);
        assertThat(info(doc, "decor").id()).isEqualTo(9);
        assertThat(MapDocument.attr(doc.root(), "nextlayerid")).isEqualTo("10");
        assertThat(doc.gids(layer(doc, "decor"))).hasSize(60).containsOnly(0);
        doc.setTiles(layer(doc, "ground"), new int[] {11}, new int[] {2}, "Paint");
        ops.duplicate("ground");
        assertThat(paths(doc)).containsSubsequence("ground", "ground copy");
        assertThat(doc.gid(layer(doc, "ground copy"), 1, 1)).isEqualTo(2);
        doc.setTiles(layer(doc, "ground copy"), new int[] {11}, new int[] {3}, "Paint");
        assertThat(doc.gid(layer(doc, "ground"), 1, 1)).as("the copy has its own tiles").isEqualTo(2);
        ops.add("front", 0, "fx", LayerKind.GROUP);
        ops.rename("decor", "details");
        ops.remove("hidden");
        assertThat(paths(doc)).contains("details", "front/fx").doesNotContain("hidden", "decor");

        save(doc);
        MapDocument reopened = MapDocument.load(doc.file());
        assertThat(reopened.check().reasons()).isEmpty();
        assertThat(reopened.gid(layer(reopened, "ground copy"), 1, 1)).isEqualTo(3);
        assertThat(add.label()).isEqualTo("Add layer decor");
        assertThat(before).doesNotContain("decor");
    }

    @Test
    void savedLayerEditsLoadInTheRuntime() throws IOException {
        MapDocument doc = open("test-map.tmx");
        LayerOps ops = new LayerOps(doc);
        ops.setParallax("ground", 0.5f, 0.5f);
        ops.setRenderLayer("ground", "background");
        ops.move("front/leaves", "", 0);
        ops.add("", 0, "decor", LayerKind.TILES);
        save(doc);

        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(doc.file(), 16f);
        assertThat(map.layerNames()).containsExactly("decor", "leaves", "sky", "ground", "collision", "hidden",
                "entities");
        MapLayer ground = map.tiled().getLayers().get("ground");
        assertThat(ground.getParallaxX()).isEqualTo(0.5f);
        assertThat(ground.getProperties().get("renderLayer")).isEqualTo("background");
    }
}
