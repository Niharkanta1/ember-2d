package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.MapLayer;
import dev.ember2d.editor.map.NewMap.LayerPreset;
import dev.ember2d.editor.map.NewMap.NewMapSpec;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * New Map (F-056): each preset writes a TMX that the runtime loads with the expected layers, render layers,
 * parallax and collision layer, and that passes the round-trip gate.
 */
class NewMapTest {

    @TempDir
    Path temp;

    @BeforeEach
    void tileset() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"));
        Files.writeString(temp.resolve("tiles.tsx"), NewTileset.tsx(new NewTileset.NewTilesetSpec("tiles",
                temp.resolve("test-tiles.png"), 64, 16, 16, 16, 0, 0)));
    }

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private Path write(LayerPreset preset) throws IOException {
        NewMapSpec spec = new NewMapSpec("level", 60, 20, 16, 16, temp.resolve("tiles.tsx"), preset);
        assertThat(NewMap.problems(spec)).isEmpty();
        Path file = temp.resolve("level-" + preset + ".tmx");
        Files.writeString(file, NewMap.tmx(spec, "tiles.tsx", 1));
        return file;
    }

    @ParameterizedTest
    @EnumSource(LayerPreset.class)
    void eachPresetLoadsInTheRuntimeAndPassesTheGate(LayerPreset preset) throws IOException {
        Path file = write(preset);
        MapDocument doc = MapDocument.load(file);
        assertThat(doc.check().reasons()).isEmpty();
        assertThat(doc.tileLayers()).allMatch(l -> l.width() == 60 && l.height() == 20);

        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(file, 16f);
        List<NewMap.PresetLayer> expected = NewMap.layers(preset);
        assertThat(map.layerNames()).containsExactlyElementsOf(expected.stream().map(NewMap.PresetLayer::name).toList());
        for (NewMap.PresetLayer layer : expected) {
            MapLayer l = map.tiled().getLayers().get(layer.name());
            assertThat(l.getParallaxX()).as(layer.name()).isEqualTo(layer.parallax());
            assertThat(l.getParallaxY()).isEqualTo(layer.parallax());
            assertThat(l.getProperties().get("renderLayer")).as(layer.name()).isEqualTo(layer.renderLayer());
        }
        assertThat(map.width()).isEqualTo(60);
        assertThat(map.collision().solid(0, 0)).as("an empty map has no solid cells").isFalse();
    }

    @Test
    void sideViewHasTheSpecsLayersAndDrawOrder() throws IOException {
        MapDocument doc = MapDocument.load(write(LayerPreset.SIDE_VIEW));
        List<String> order = DrawOrder.assumedRenderLayers(doc, List.of());
        assertThat(order).containsExactly("background", "world", "foreground");
        assertThat(DrawOrder.of(doc, order)).containsExactly(
                new DrawOrder.DrawOrderEntry("background", List.of("sky", "far"), true),
                new DrawOrder.DrawOrderEntry("world", List.of("ground"), true),
                new DrawOrder.DrawOrderEntry("foreground", List.of("front"), true));
    }

    @Test
    void topDownLayers() {
        assertThat(NewMap.layers(LayerPreset.TOP_DOWN)).extracting(NewMap.PresetLayer::name)
                .containsExactly("floor", "walls", "above", "collision");
    }

    @Test
    void createWritesUnderMapsWithARelativeTilesetAndRefusesAnExistingFile() throws IOException {
        Path assets = temp.resolve("assets");
        Path tiles = Files.createDirectories(assets.resolve("tiles"));
        Files.copy(temp.resolve("tiles.tsx"), tiles.resolve("tiles.tsx"));
        Files.copy(temp.resolve("test-tiles.png"), tiles.resolve("test-tiles.png"));
        NewMapSpec spec = new NewMapSpec("cave", 8, 4, 16, 16, tiles.resolve("tiles.tsx"), LayerPreset.TOP_DOWN);

        Path file = NewMap.create(assets, spec);

        assertThat(file).isEqualTo(assets.resolve("maps/cave.tmx"));
        assertThat(Files.readString(file)).contains("source=\"../tiles/tiles.tsx\"");
        assertThat(MapDocument.load(file).check().reasons()).isEmpty();
        MapTestSupport.installGdx();
        assertThat(MapTestSupport.runtimeMap(file, 16f).layerNames()).contains("floor", "walls");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NewMap.create(assets, spec))
                .isInstanceOf(IOException.class).hasMessageContaining("maps/cave.tmx already exists");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NewMap.create(assets,
                new NewMapSpec("Bad Name", 8, 4, 16, 16, null, LayerPreset.EMPTY))).isInstanceOf(IOException.class);
    }

    @Test
    void badSettingsAreReported() {
        assertThat(NewMap.problems(new NewMapSpec("Level 1", 0, 20, 16, 16, null, LayerPreset.EMPTY))).hasSize(3);
    }

    @Test
    void aNewMapIsEditableAndSavesBackAsWritten() throws IOException {
        Path file = write(LayerPreset.SIDE_VIEW);
        MapDocument doc = MapDocument.load(file);
        doc.setTiles(MapDocumentRoundTripTest.layer(doc, "far"), new int[] {0, 1}, new int[] {1, 2}, "Paint");
        new LayerOps(doc).setParallax("far", 0.5f, 0.5f);   // unchanged value: nothing to write
        Files.write(file, doc.write().get(file));
        MapDocument reopened = MapDocument.load(file);
        assertThat(reopened.check().reasons()).isEmpty();
        assertThat(reopened.gid(MapDocumentRoundTripTest.layer(reopened, "far"), 1, 0)).isEqualTo(2);
    }
}
