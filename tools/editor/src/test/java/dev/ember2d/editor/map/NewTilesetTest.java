package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.map.NewTileset.NewTilesetSpec;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** New Tileset from Image (F-056): the grid from image size, margin and spacing; uneven sizes reported. */
class NewTilesetTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private static NewTilesetSpec spec(int w, int h, int tile, int margin, int spacing) {
        return new NewTilesetSpec("tiles", Path.of("tiles.png"), w, h, tile, tile, margin, spacing);
    }

    @Test
    void columnsAndCountFromTheImage() {
        NewTilesetSpec s = spec(128, 64, 16, 0, 0);
        assertThat(NewTileset.columns(s)).isEqualTo(8);
        assertThat(NewTileset.tileCount(s)).as("the worked example: 32 tiles").isEqualTo(32);
        assertThat(NewTileset.problems(s)).isEmpty();
    }

    @Test
    void marginAndSpacing() {
        NewTilesetSpec s = spec(2 + 16 * 3 + 2 * 1 + 2, 2 + 16 + 2, 16, 2, 1);   // 3 columns, 1 row
        assertThat(NewTileset.columns(s)).isEqualTo(3);
        assertThat(NewTileset.rows(s)).isEqualTo(1);
        assertThat(NewTileset.problems(s)).isEmpty();
        assertThat(NewTileset.tsx(s)).contains(" spacing=\"1\" margin=\"2\" tilecount=\"3\" columns=\"3\"");
    }

    @Test
    void unevenSizesAreWarningsAndBadSettingsAreErrors() {
        var uneven = NewTileset.problems(spec(130, 64, 16, 0, 0));
        assertThat(uneven).containsExactly("The image width 130 does not divide evenly: 2 px left over");
        assertThat(NewTileset.onlyWarnings(uneven)).isTrue();
        assertThat(NewTileset.problems(spec(8, 8, 16, 0, 0))).containsExactly("The image is smaller than one tile");
        assertThat(NewTileset.problems(spec(64, 64, 0, 0, 0))).isNotEmpty();
        assertThat(NewTileset.onlyWarnings(NewTileset.problems(spec(64, 64, 0, 0, 0)))).isFalse();
    }

    @Test
    void createWritesBesideTheImageAndCopyInCopiesIntoMaps() throws IOException {
        Path assets = Files.createDirectories(temp.resolve("assets"));
        Path copied = NewTileset.copyIn(MapTestSupport.fixtures().resolve("test-tiles.png"), assets);
        assertThat(copied).isEqualTo(assets.resolve("maps/test-tiles.png"));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> NewTileset.copyIn(MapTestSupport.fixtures().resolve("test-tiles.png"), assets))
                .hasMessageContaining("already exists");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> NewTileset.copyIn(MapTestSupport.fixtures().resolve("icons.tsx"), assets))
                .hasMessageContaining("PNG");

        int[] size = MapFiles.pngSize(copied);
        NewTilesetSpec s = new NewTilesetSpec("tiles", copied, size[0], size[1], 16, 16, 0, 0);
        Path tsx = NewTileset.create(s);
        assertThat(tsx).isEqualTo(assets.resolve("maps/tiles.tsx"));
        assertThat(Files.readString(tsx)).isEqualTo(NewTileset.tsx(s));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NewTileset.create(s))
                .hasMessageContaining("already exists");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> NewTileset.create(
                new NewTilesetSpec("big", copied, size[0], size[1], 32, 32, 0, 0)))
                .hasMessageContaining("smaller than one tile");
    }

    @Test
    void writesTiledTsxThatTheRuntimeLoads() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"));
        NewTilesetSpec s = new NewTilesetSpec("icons", temp.resolve("test-tiles.png"), 64, 16, 16, 16, 0, 0);
        String tsx = NewTileset.tsx(s);
        assertThat(tsx).isEqualTo("""
                <?xml version="1.0" encoding="UTF-8"?>
                <tileset version="1.10" name="icons" tilewidth="16" tileheight="16" tilecount="4" columns="4">
                 <image source="test-tiles.png" width="64" height="16"/>
                </tileset>
                """);
        Files.writeString(temp.resolve("icons.tsx"), tsx);
        Path map = temp.resolve("m.tmx");
        Files.writeString(map, NewMap.tmx(new NewMap.NewMapSpec("m", 4, 2, 16, 16, temp.resolve("icons.tsx"),
                NewMap.LayerPreset.EMPTY), "icons.tsx", 1));
        MapTestSupport.installGdx();
        TileMap loaded = MapTestSupport.runtimeMap(map, 16f);
        assertThat(loaded.tiled().getTileSets().getTileSet("icons").size()).isEqualTo(4);
    }
}
