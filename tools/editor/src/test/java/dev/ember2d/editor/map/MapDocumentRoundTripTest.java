package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The round-trip gate (F-056): every map in the repository either writes back unchanged or opens read-only with the
 * right reason; every encoding the editor supports writes back the same tiles; edits change only what was edited.
 */
class MapDocumentRoundTripTest {

    @TempDir
    Path temp;

    @Test
    void everyRepositoryMapPassesTheGateOrHasTheRightReason() throws IOException {
        List<Path> maps = MapTestSupport.repositoryMaps();
        assertThat(maps).as("demo and fixture maps found").hasSizeGreaterThan(30);
        List<String> failures = new ArrayList<>();
        int safe = 0;
        for (Path map : maps) {
            MapDocument.RoundTrip result = MapDocument.load(map).check();
            String name = map.getFileName().toString();
            if (name.equals("infinite.tmx")) {
                assertThat(result.safe()).isFalse();
                assertThat(result.reasons()).anyMatch(r -> r.contains("infinite maps are not supported"));
            } else if (name.equals("iso.tmx")) {
                assertThat(result.safe()).isFalse();
                assertThat(result.reasons()).anyMatch(r -> r.contains("isometric maps are not supported"));
            } else if (!result.safe()) {
                failures.add(map + ": " + result.reasons());
            } else {
                safe++;
            }
        }
        assertThat(failures).as("maps that should pass the gate").isEmpty();
        assertThat(safe).isEqualTo(maps.size() - 2);
    }

    @Test
    void anUnchangedTiledMapIsWrittenByteForByte() throws IOException {
        Path file = MapTestSupport.repoRoot().resolve("demos/demo-platformer/core/assets/maps/level1.tmx");
        MapDocument doc = MapDocument.load(file);
        assertThat(new String(doc.write().get(file), StandardCharsets.UTF_8))
                .isEqualTo(Files.readString(file, StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"base64", "zlib", "gzip"})
    void everySupportedEncodingRoundTripsAndKeepsItsEncoding(String variant) throws IOException {
        Path file = reencode(MapTestSupport.fixtures().resolve("test-map.tmx"), variant);
        MapDocument doc = MapDocument.load(file);
        assertThat(doc.check().safe()).as(doc.check().reasons().toString()).isTrue();

        MapDocument.TileLayerRef ground = layer(doc, "ground");
        int before = doc.gid(ground, 1, 0);
        doc.setTiles(ground, new int[] {1}, new int[] {3 | TilePaint.FLIP_H}, "Paint");
        String written = new String(doc.write().get(file), StandardCharsets.UTF_8);
        assertThat(written).contains("encoding=\"base64\"");
        if (!variant.equals("base64")) {
            assertThat(written).contains("compression=\"" + variant + "\"");
        }
        Files.writeString(file, written);
        MapDocument reopened = MapDocument.load(file);
        assertThat(reopened.gid(layer(reopened, "ground"), 1, 0)).isEqualTo(3 | TilePaint.FLIP_H);
        assertThat(before).isEqualTo(0);
        assertThat(reopened.check().safe()).isTrue();
    }

    @Test
    void tmjBase64RoundTrips() throws IOException {
        Path src = MapTestSupport.fixtures().resolve("test-map.tmj");
        String text = Files.readString(src);
        MapDocument csv = MapDocument.load(src);
        // turn the first tile layer's data into zlib base64
        int[] gids = csv.gids(layer(csv, "ground"));
        Matcher m = Pattern.compile("\"data\":\\s*\\[[^\\]]*\\]").matcher(text);
        assertThat(m.find()).isTrue();
        String b64 = TileData.encodeBase64(gids, "zlib");
        text = text.substring(0, m.start()) + "\"compression\": \"zlib\", \"encoding\": \"base64\", \"data\": \""
                + b64 + "\"" + text.substring(m.end());
        Path file = temp.resolve("b64.tmj");
        Files.writeString(file, text);
        MapDocument doc = MapDocument.load(file);
        assertThat(doc.check().safe()).as(doc.check().reasons().toString()).isTrue();
        assertThat(doc.gids(layer(doc, "ground"))).containsExactly(gids);
    }

    @Test
    void zstdAndOldXmlTileDataOpenReadOnly() throws IOException {
        Path file = temp.resolve("zstd.tmx");
        Files.writeString(file, Files.readString(MapTestSupport.fixtures().resolve("test-map.tmx"))
                .replaceFirst("<data encoding=\"csv\">[^<]*</data>",
                        "<data encoding=\"base64\" compression=\"zstd\">KLUv/QBYAQAAAA==</data>"));
        assertThat(MapDocument.load(file).check().reasons())
                .anyMatch(r -> r.contains("layer ground uses zstd compression"));

        Path xml = temp.resolve("xml.tmx");
        Files.writeString(xml, Files.readString(MapTestSupport.fixtures().resolve("test-map.tmx"))
                .replaceFirst("<data encoding=\"csv\">[^<]*</data>", "<data>" + "<tile gid=\"1\"/>".repeat(60) + "</data>"));
        assertThat(MapDocument.load(xml).check().reasons()).anyMatch(r -> r.contains("old XML tile format"));
    }

    @Test
    void aParseErrorNamesTheFileAndLine() throws IOException {
        Path file = temp.resolve("broken.tmx");
        Files.writeString(file, "<?xml version=\"1.0\"?>\n<map>\n <layer name=\"a\">\n</map>\n");
        assertThatThrownBy(() -> MapDocument.load(file)).isInstanceOf(IOException.class)
                .hasMessageContaining("broken.tmx").hasMessageContaining("line 4");
    }

    @Test
    void aPaintedCellIsTheOnlyDifference() throws IOException {
        Path file = temp.resolve("test-map.tmx");
        Files.copy(MapTestSupport.fixtures().resolve("test-map.tmx"), file);
        MapDocument doc = MapDocument.load(file);
        MapDocument.TileLayerRef ground = layer(doc, "ground");
        doc.setTiles(ground, new int[] {2 * 10 + 4}, new int[] {2}, "Paint");
        String before = Files.readString(file);
        String after = new String(doc.write().get(file), StandardCharsets.UTF_8);
        assertThat(after).isEqualTo(before.replace("0,0,0,0,0,0,0,0,0,0,\n0,0,0,0,0,0,0,0,0,0,\n0,0,2,2,2",
                "0,0,0,0,0,0,0,0,0,0,\n0,0,0,0,2,0,0,0,0,0,\n0,0,2,2,2"));
        Map<Path, byte[]> files = doc.write();
        assertThat(files).as("no external tileset changed").containsOnlyKeys(file);
    }

    static MapDocument.TileLayerRef layer(MapDocument doc, String path) {
        return doc.tileLayers().stream().filter(l -> l.path().equals(path)).findFirst().orElseThrow();
    }

    /** test-map.tmx with every CSV layer re-encoded as base64 (raw, zlib or gzip). */
    private Path reencode(Path source, String variant) throws IOException {
        String text = Files.readString(source);
        Matcher m = Pattern.compile("<data encoding=\"csv\">([^<]*)</data>").matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int[] gids = TileData.decodeCsv(m.group(1), 60);
            String compression = variant.equals("base64") ? null : variant;
            String attrs = compression == null ? "encoding=\"base64\""
                    : "encoding=\"base64\" compression=\"" + compression + "\"";
            m.appendReplacement(sb, Matcher.quoteReplacement("<data " + attrs + ">\n   "
                    + TileData.encodeBase64(gids, compression) + "\n  </data>"));
        }
        m.appendTail(sb);
        Path file = temp.resolve("test-map-" + variant + ".tmx");
        Files.writeString(file, sb.toString());
        return file;
    }
}
