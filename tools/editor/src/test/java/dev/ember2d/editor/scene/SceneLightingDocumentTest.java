package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The scene file's lighting block in the editor (F-060): read, edit, write and report. */
class SceneLightingDocumentTest {

    @TempDir
    Path dir;

    private final EcsSceneDocumentStore store = new EcsSceneDocumentStore();

    private static final String LIT = """
            { "version": 1,
              "settings": { "lighting": {
                "normalMapPairs": { "tex.bricks": "tex.bricks_n" }, "mode": "MULTIPLY_2X", "ambient": "#4a4670",
                "sun": { "elevation": 0.4, "enabled": true }, "bands": 3, "lightmapScale": 0.5 } },
              "entities": [] }
            """;

    @Test
    void theBlockIsReadAndWrittenInTheSpecsKeyOrder() throws IOException {
        Path file = dir.resolve("main.scene.json");
        Files.writeString(file, LIT);

        SceneLightingDocument l = store.load(file).settings().lighting();
        assertThat(l.ambient()).isEqualTo("#4a4670");
        assertThat(l.mode()).isEqualTo("MULTIPLY_2X");
        assertThat(l.bands()).isEqualTo(3);
        assertThat(l.lightmapScale()).isEqualTo(0.5f);
        assertThat(l.sun().enabled()).isTrue();
        assertThat(l.sun().elevation()).isEqualTo(0.4f);
        assertThat(l.normalMapPairs()).containsEntry("tex.bricks", "tex.bricks_n");
        assertThat(l.problems()).isEmpty();

        store.save(file, store.load(file));
        String saved = Files.readString(file);
        assertThat(saved.indexOf("\"ambient\"")).isLessThan(saved.indexOf("\"sun\""));
        assertThat(saved.indexOf("\"sun\"")).isLessThan(saved.indexOf("\"bands\""));
        assertThat(saved.indexOf("\"enabled\"")).isLessThan(saved.indexOf("\"elevation\""));
        assertThat(saved.indexOf("\"mode\"")).isLessThan(saved.indexOf("\"normalMapPairs\""));
        assertThat(saved).contains("\"bands\": 3").contains("\"lightmapScale\": 0.5");
        assertThat(store.load(file)).isEqualTo(store.load(file));
        assertThat(store.load(file).settings().lighting()).isEqualTo(l);
    }

    @Test
    void editsSetAndClearValuesAndAnEmptySunIsDropped() {
        SceneLightingDocument l = SceneLightingDocument.EMPTY.withAmbient("#102030ff").withBands(2)
                .withCompositeLayer(" glow ").withNormalMapPair("tex.a", "tex.a_n").withNormalMapPair("tex.b", "tex.b_n")
                .withSun(SceneLightingDocument.Sun.EMPTY);
        assertThat(l.compositeLayer()).isEqualTo("glow");
        assertThat(l.sun()).isNull();
        assertThat(l.normalMapPairs().keySet()).containsExactly("tex.a", "tex.b");
        SceneLightingDocument cleared = l.withBands(null).withCompositeLayer("").withNormalMapPair("tex.a", null);
        assertThat(cleared.bands()).isNull();
        assertThat(cleared.compositeLayerOrDefault()).isEqualTo("lighting");
        assertThat(cleared.normalMapPairs().keySet()).containsExactly("tex.b");
    }

    @Test
    void sceneWithoutTheBlockStaysWithoutIt() throws IOException {
        Path file = dir.resolve("plain.scene.json");
        Files.writeString(file, "{ \"version\": 1, \"settings\": { \"map\": \"map.a\" }, \"entities\": [] }");
        EcsSceneDocument doc = store.load(file);
        assertThat(doc.settings().lighting()).isNull();
        store.save(file, doc);
        assertThat(Files.readString(file)).doesNotContain("lighting");
        store.save(file, doc.withSettings(doc.settings().withLighting(SceneLightingDocument.EMPTY)));
        assertThat(Files.readString(file)).contains("\"lighting\": {}");
    }

    @Test
    void outOfRangeValuesOpenAndAreReportedWrongTypesDoNot() throws IOException {
        SceneLightingDocument bad = SceneLightingDocument.EMPTY.withAmbient("dark").withAmbientIntensity(9f)
                .withMode("ADD").withLightmapScale(0.3f).withBands(300);
        assertThat(bad.problems()).hasSize(5);

        Path file = dir.resolve("bad.scene.json");
        Files.writeString(file, "{ \"version\": 1, \"settings\": { \"lighting\": { \"glow\": 1 } }, \"entities\": [] }");
        assertThatThrownBy(() -> store.load(file)).hasMessageContaining("glow");
        Files.writeString(file, "{ \"version\": 1, \"settings\": { \"lighting\": { \"bands\": \"x\" } }, \"entities\": [] }");
        assertThatThrownBy(() -> store.load(file)).hasMessageContaining("bands");
    }

    @Test
    void coloursConvertBothWays() {
        assertThat(SceneLightingDocument.parseColor("#ff000080")).containsExactly(1f, 0f, 0f, 128 / 255f);
        assertThat(SceneLightingDocument.parseColor("00ff00")).containsExactly(0f, 1f, 0f, 1f);
        assertThat(SceneLightingDocument.parseColor("#12")).isNull();
        assertThat(SceneLightingDocument.hex(1f, 0.5f, 0f, 1f)).isEqualTo("#ff8000ff");
    }
}
