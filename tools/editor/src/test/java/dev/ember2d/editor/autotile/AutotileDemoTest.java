package dev.ember2d.editor.autotile;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Built-in demo tables can be edited but are never saved; a table on the wrong tileset is called out. */
class AutotileDemoTest {

    @TempDir
    Path temp;

    @Test
    void aDemoTableIsEditableButNeverSaved() throws IOException {
        Path file = temp.resolve("tiles/pond.autotile.json");
        Files.createDirectories(file.getParent());
        String text = "{\"version\": 1, \"layout\": \"wang16\", \"terrain\": \"water\", \"fill\": 3, \"tiles\": {}}\n";
        Files.writeString(file, text, StandardCharsets.UTF_8);

        AutotilePanel demo = AutotilePanel.open(file, "Built-in demo: changes are never saved.");

        assertThat(demo.readOnly()).as("demo tables can be edited").isFalse();
        assertThat(demo.saveBlockedReason()).contains("never saved");
        assertThat(demo.dirty()).as("demo edits never count as unsaved").isFalse();
        assertThat(demo.save()).contains("never saved");
        assertThat(Files.readString(file, StandardCharsets.UTF_8)).isEqualTo(text);

        AutotilePanel own = AutotilePanel.open(file, null);
        assertThat(own.saveBlockedReason()).isNull();
        assertThat(own.save()).isNull();

        Files.writeString(file, "not json", StandardCharsets.UTF_8);
        assertThat(AutotilePanel.open(file, null).readOnly()).as("a broken file stays read-only").isTrue();
    }

    @Test
    void idsPastTheTilesetsEndAreCalledOut() {
        Path edge = Path.of("maps/edge16.tsx");
        Path blob = Path.of("maps/blob47.tsx");

        assertThat(AutotileFiles.tilesetMismatch(Set.of(0, 12, 48), 20, edge, blob))
                .isEqualTo("This table uses tiles up to 48, but edge16.tsx has 20 tiles: is it the right tileset?"
                        + " The table's name matches blob47.tsx.");
        assertThat(AutotileFiles.tilesetMismatch(Set.of(48), 20, edge, null)).doesNotContain("matches");
        assertThat(AutotileFiles.tilesetMismatch(Set.of(48), 20, blob, blob)).doesNotContain("matches");
        assertThat(AutotileFiles.tilesetMismatch(Set.of(0, 19), 20, edge, blob)).as("ids that fit").isNull();
        assertThat(AutotileFiles.tilesetMismatch(List.of(), 20, edge, blob)).isNull();
        assertThat(AutotileFiles.tilesetMismatch(Set.of(48), 0, edge, blob)).as("unknown tile count").isNull();
    }
}
