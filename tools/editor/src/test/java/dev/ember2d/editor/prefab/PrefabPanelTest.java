package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.ComponentSchemaDocumentTest;
import dev.ember2d.editor.scene.EcsSceneDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Prefabs panel's state without UI: saving, the demo rule, conflicts, problems and the preview (F-053). */
class PrefabPanelTest {

    @TempDir
    Path assets;

    private final List<Boolean> taskRuns = new ArrayList<>();
    private ComponentSchemaDocument schema;
    private PrefabPanel.Host host;

    @BeforeEach
    void setUp() throws IOException {
        schema = ComponentSchemaDocument.parse(ComponentSchemaDocumentTest.SCHEMA, "s");
        write("prefabs/sign.json", "{\"version\": 2, \"components\": {\"Text\": {\"text\": \"Hi\"}}}");
        write("prefabs/old.json", "{\"version\": 1, \"components\": {}}");
        write("prefabs/broken.json", "{\"components\": {}}");
        host = new PrefabPanel.Host() {
            @Override
            public ComponentSchemaDocument schema() {
                return schema;
            }

            @Override
            public void prefabFilesChanged(boolean manifest) {
                taskRuns.add(manifest);
            }

            @Override
            public int renameInOpenScene(String from, String to) {
                return 0;
            }

            @Override
            public Path openSceneFile() {
                return null;
            }

            @Override
            public void inspect() {
            }
        };
    }

    private Path write(String rel, String text) throws IOException {
        Path file = assets.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));
        return file;
    }

    private PrefabPanel panel(String saveBlockedReason) {
        return new PrefabPanel(new PrefabStore(assets, p -> { }), saveBlockedReason);
    }

    @Test
    void listsVersionsAndReportsUnreadableAndOldFiles() {
        PrefabPanel panel = panel(null);

        assertThat(panel.entries()).extracting(PrefabPanel.Entry::id).containsExactly("broken", "old", "sign");
        assertThat(panel.entries().get(0).error()).contains("version");
        assertThat(panel.problems(schema)).anyMatch(p -> p.startsWith("Prefabs: prefabs/broken.json"))
                .anyMatch(p -> p.startsWith("Prefabs: prefabs/old.json: version 1 is older than version 2"));
        panel.select("broken");
        assertThat(panel.selectedDocument()).isNull();
    }

    @Test
    void savesAValidEditThenRunsTheTasksWithoutTheManifest() throws IOException {
        PrefabPanel panel = panel(null);
        panel.select("sign");
        PrefabDocument edited = panel.selectedDocument().updateComponent("Text", "{\"text\": \"Bye\"}");
        panel.edit("sign", edited, "Edit");

        assertThat(panel.dirtyIds()).containsExactly("sign");
        assertThat(panel.save(host)).isNull();
        assertThat(panel.dirty()).isFalse();
        assertThat(new PrefabStore(assets, p -> { }).load("sign")).isEqualTo(edited);
        assertThat(taskRuns).containsExactly(false);
    }

    @Test
    void schemaErrorsBlockTheSaveAndNameTheField() throws IOException {
        PrefabPanel panel = panel(null);
        panel.select("sign");
        panel.edit("sign", panel.selectedDocument().updateComponent("Text", "{\"text\": 3}"), "Edit");

        assertThat(panel.save(host)).contains("prefabs/sign.json: Text.text: expected a string");
        assertThat(panel.dirty()).isTrue();
        assertThat(panel.problems(schema)).contains("Prefab fields: prefabs/sign.json: Text.text: expected a string");
        assertThat(taskRuns).isEmpty();
    }

    @Test
    void aFileChangedOnDiskIsNotOverwrittenWithoutAsking() throws IOException {
        PrefabPanel panel = panel(null);
        panel.select("sign");
        panel.edit("sign", panel.selectedDocument().addComponent("Odd"), "Add");
        Path file = assets.resolve("prefabs/sign.json");
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2021-01-01T00:00:00Z")));

        assertThat(panel.save(host)).isEqualTo("The file changed on disk");
        assertThat(Files.readString(file)).doesNotContain("Odd");
        assertThat(panel.saveAll(host)).as("the exit prompt overwrites").isTrue();
        assertThat(Files.readString(file)).contains("Odd");
    }

    @Test
    void builtInDemosAreEditableButNeverSavedOrDirty() throws IOException {
        PrefabPanel panel = panel("Built-in demos are never saved.");
        panel.select("sign");
        panel.edit("sign", panel.selectedDocument().updateComponent("Text", "{\"text\": \"Bye\"}"), "Edit");

        assertThat(panel.selectedDocument().components().get("Text")).contains("Bye");
        assertThat(panel.dirty()).isFalse();
        assertThat(panel.saveBlocked()).isTrue();
        assertThat(panel.saveAll(host)).isTrue();
        assertThat(Files.readString(assets.resolve("prefabs/sign.json"))).contains("Hi");
        assertThat(taskRuns).isEmpty();
    }

    @Test
    void undoRedoFollowTheSelectedPrefab() throws IOException {
        PrefabPanel panel = panel(null);
        panel.select("old");
        panel.edit("old", panel.selectedDocument().addComponent("Text"), "Add Text");

        assertThat(panel.undoLabel()).isEqualTo("Add Text");
        panel.select("sign");
        assertThat(panel.canUndo()).isFalse();
        panel.select("old");
        panel.undo();
        assertThat(panel.selectedDocument().components()).isEmpty();
        assertThat(panel.dirty()).isFalse();
        panel.redo();
        assertThat(panel.selectedDocument().components()).containsKey("Text");
    }

    @Test
    void thePreviewIsTheEditedPrefabAtTheOriginWithoutTransform() throws IOException {
        PrefabPanel panel = panel(null);
        assertThat(panel.previewScene()).isNull();
        panel.select("sign");
        panel.edit("sign", panel.selectedDocument().addComponent("Transform"), "Add");

        EcsSceneDocument preview = panel.previewScene();
        assertThat(preview.entities()).singleElement().satisfies(e -> {
            assertThat(e.prefab()).isNull();
            assertThat(e.x()).isZero();
            assertThat(e.components()).containsOnlyKeys("Text");
        });
        assertThat(panel.previewScene()).as("cached while the document is unchanged").isSameAs(preview);
    }
}
