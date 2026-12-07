package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Map editor file helpers (F-056): listing, PNG size, relative sources and the all-or-nothing save. */
class MapFilesTest {

    @TempDir
    Path temp;

    @Test
    void listsTheGamesMapsTilesetsAndImages() throws IOException {
        Path maps = Files.createDirectories(temp.resolve("maps/sub"));
        Files.writeString(temp.resolve("maps/a.tmx"), "x");
        Files.writeString(maps.resolve("b.TMJ"), "x");
        Files.writeString(temp.resolve("maps/t.tsx"), "x");
        Files.writeString(temp.resolve("readme.txt"), "x");
        MapTestSupport.copyInto(temp, MapTestSupport.fixtures().resolve("test-tiles.png"));

        assertThat(MapFiles.maps(temp)).extracting(p -> temp.relativize(p).toString().replace('\\', '/'))
                .containsExactly("maps/a.tmx", "maps/sub/b.TMJ");
        assertThat(MapFiles.tilesets(temp)).hasSize(1);
        assertThat(MapFiles.images(temp)).extracting(p -> p.getFileName().toString()).containsExactly("test-tiles.png");
        assertThat(MapFiles.maps(temp.resolve("missing"))).isEmpty();
    }

    @Test
    void readsPngSizeAndTilesetTileSize() throws IOException {
        assertThat(MapFiles.pngSize(MapTestSupport.fixtures().resolve("test-tiles.png"))).containsExactly(64, 16);
        Path notPng = Files.writeString(temp.resolve("x.png"), "not an image at all, really");
        assertThatThrownBy(() -> MapFiles.pngSize(notPng)).isInstanceOf(IOException.class);
        assertThat(MapFiles.tileSize(MapTestSupport.fixtures().resolve("icons.tsx"))).hasSize(2);
        assertThat(MapFiles.tileSize(notPng)).isNull();
    }

    @Test
    void relativeSourcesUseForwardSlashes() {
        assertThat(MapFiles.relative(temp.resolve("maps"), temp.resolve("tiles/terrain.tsx")))
                .isEqualTo("../tiles/terrain.tsx");
        assertThat(MapFiles.relative(temp.resolve("maps"), temp.resolve("maps/t.tsx"))).isEqualTo("t.tsx");
    }

    @Test
    void writesEveryFileAndLeavesNoTemporaryFiles() throws IOException {
        Path a = Files.writeString(temp.resolve("a.tmx"), "old a");
        Path b = temp.resolve("new/b.tsx");
        Map<Path, byte[]> files = new LinkedHashMap<>();
        files.put(a, "new a".getBytes(StandardCharsets.UTF_8));
        files.put(b, "new b".getBytes(StandardCharsets.UTF_8));

        MapFiles.writeAll(files);

        assertThat(Files.readString(a)).isEqualTo("new a");
        assertThat(Files.readString(b)).isEqualTo("new b");
        try (var list = Files.list(temp)) {
            assertThat(list.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder("a.tmx", "new");
        }
    }

    @Test
    void aFailedWriteLeavesTheOldFiles() throws IOException {
        Path a = Files.writeString(temp.resolve("a.tmx"), "old a");
        Path blocker = Files.writeString(temp.resolve("blocker"), "a file, not a folder");
        Map<Path, byte[]> files = new LinkedHashMap<>();
        files.put(a, "new a".getBytes(StandardCharsets.UTF_8));
        files.put(blocker.resolve("b.tsx"), "new b".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> MapFiles.writeAll(files)).isInstanceOf(IOException.class);

        assertThat(Files.readString(a)).as("not replaced: the second file could not be written").isEqualTo("old a");
        try (var list = Files.list(temp)) {
            assertThat(list.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder("a.tmx", "blocker");
        }
    }
}
