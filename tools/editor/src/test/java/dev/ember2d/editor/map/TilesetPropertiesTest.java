package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.collision.TileGrid;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Collision flags in the tileset palette (F-056): {@code solid} / {@code oneWay} written as Tiled writes a bool tile
 * property, in external TSX/TSJ and embedded tilesets; other tile data kept; the runtime reads the flags.
 */
class TilesetPropertiesTest {

    @TempDir
    Path temp;

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    /** demo-platformer level1.tmx with its external terrain.tsx (and images) in a temporary folder. */
    private MapDocument platformerLevel() throws IOException {
        Path maps = MapTestSupport.repoRoot().resolve("demos/demo-platformer/core/assets/maps");
        MapTestSupport.copyInto(temp, maps.resolve("level1.tmx"), maps.resolve("terrain.tsx"),
                maps.resolve("terrain.png"), maps.resolve("background.png"));
        return MapDocument.load(temp.resolve("level1.tmx"));
    }

    @Test
    void settingAFlagWritesTheExternalTilesetOnly() throws IOException {
        MapDocument doc = platformerLevel();
        MapDocument.Tileset terrain = doc.tilesets().get(0);
        assertThat(terrain.file()).isEqualTo(temp.resolve("terrain.tsx"));
        assertThat(terrain.columns()).isEqualTo(22);
        assertThat(TilesetProperties.flag(doc, terrain, 6, TilesetProperties.SOLID)).isTrue();
        assertThat(TilesetProperties.flag(doc, terrain, 5, TilesetProperties.SOLID)).isFalse();

        MapDocument.TileLayerRef ground = MapDocumentRoundTripTest.layer(doc, "ground");
        assertThat(doc.gid(ground, 5, 0)).isZero();
        doc.setTiles(ground, new int[] {5}, new int[] {6}, "Paint");   // tile id 5 at (5, 0)
        TilesetProperties.setFlag(doc, terrain, 5, TilesetProperties.SOLID, true);
        TilesetProperties.setFlag(doc, terrain, 39, TilesetProperties.ONE_WAY, false);
        assertThat(doc.changedTilesets()).containsExactly(temp.resolve("terrain.tsx"));
        Map<Path, byte[]> files = doc.write();
        String tsx = new String(files.get(temp.resolve("terrain.tsx")), StandardCharsets.UTF_8);
        String nl = tsx.contains("\r\n") ? "\r\n" : "\n";
        assertThat(tsx).contains(" <tile id=\"5\">" + nl + "  <properties>" + nl
                + "   <property name=\"solid\" type=\"bool\" value=\"true\"/>" + nl + "  </properties>" + nl
                + " </tile>" + nl + " <tile id=\"6\">");
        assertThat(tsx).as("an emptied tile is removed").doesNotContain("<tile id=\"39\"");
        assertThat(tsx).as("other tiles kept").contains("<tile id=\"40\"><properties><property name=\"oneWay\"");

        for (var e : files.entrySet()) {
            Files.write(e.getKey(), e.getValue());
        }
        doc.markSaved();
        assertThat(doc.changedTilesets()).isEmpty();
        assertThat(MapDocument.load(doc.file()).check().reasons()).isEmpty();

        // the game reads the flag: a small map on the same tileset (level1 needs its Tiled project for class
        // properties) with tile id 5 at (5, 0)
        Path probe = temp.resolve("probe.tmx");
        Files.writeString(probe, NewMap.tmx(new NewMap.NewMapSpec("probe", 8, 2, 16, 16, temp.resolve("terrain.tsx"),
                NewMap.LayerPreset.EMPTY), "terrain.tsx", 1));
        MapDocument probeDoc = MapDocument.load(probe);
        probeDoc.setTiles(MapDocumentRoundTripTest.layer(probeDoc, "ground"), new int[] {5, 4}, new int[] {6, 5},
                "Paint");
        Files.write(probe, probeDoc.write().get(probe));
        MapTestSupport.installGdx();
        TileMap map = MapTestSupport.runtimeMap(probe, 16f);
        TileGrid grid = map.collision();
        assertThat(grid.solid(5, map.height() - 1)).as("the flagged tile is solid in the game (rows from the bottom)")
                .isTrue();
        assertThat(grid.solid(4, map.height() - 1)).as("tile id 4 has no flag").isFalse();
    }

    @Test
    void flagsOnAnEmbeddedTilesetAreUndoable() throws IOException {
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-map.tmx"));
        MapDocument doc = MapDocument.load(temp.resolve("test-map.tmx"));
        MapDocument.Tileset tiles = doc.tilesets().get(0);
        assertThat(tiles.file()).isNull();
        assertThat(TilesetProperties.animation(doc, tiles, 2)).extracting(TilesetProperties.Frame::tileId)
                .containsExactly(2, 3);
        assertThat(TilesetProperties.flag(doc, tiles, 3, TilesetProperties.SOLID)).as("\"yes\" is not true")
                .isFalse();
        assertThat(TilesetProperties.properties(doc, tiles, 3)).containsEntry("solid", "yes");

        String before = doc.serializeMap(false);
        MapDocument.Change change = TilesetProperties.setFlag(doc, tiles, 2, TilesetProperties.ONE_WAY, true);
        assertThat(TilesetProperties.flag(doc, tiles, 2, TilesetProperties.ONE_WAY)).isTrue();
        assertThat(TilesetProperties.animation(doc, tiles, 2)).as("the animation is kept").hasSize(2);
        change.apply(doc, true);
        assertThat(doc.serializeMap(false)).isEqualTo(before);
        assertThat(doc.changedTilesets()).isEmpty();
    }

    @Test
    void tsjTilesetsGetJsonFlags() throws IOException {
        Path spike = MapTestSupport.repoRoot().resolve("demos/demo-platformer/core/assets/spike");
        MapTestSupport.copyInto(temp, spike.resolve("s02-level.tmj"), spike.resolve("s02-icons.tsj"));
        MapDocument doc = MapDocument.load(temp.resolve("s02-level.tmj"));
        MapDocument.Tileset icons = doc.tilesets().stream().filter(t -> t.file() != null).findFirst().orElseThrow();
        TilesetProperties.setFlag(doc, icons, 1, TilesetProperties.SOLID, true);
        String tsj = new String(doc.write().get(icons.file()), StandardCharsets.UTF_8);
        assertThat(tsj).containsSubsequence("\"tiles\": [", "\"id\": 1", "\"name\": \"solid\"", "\"type\": \"bool\"",
                "\"value\": true");
        TilesetProperties.setFlag(doc, icons, 1, TilesetProperties.SOLID, false);
        assertThat(doc.changedTilesets()).as("back to the file's content").isEmpty();
    }
}
