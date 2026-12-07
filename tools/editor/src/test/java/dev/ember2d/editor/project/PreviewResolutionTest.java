package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.project.WorkspaceStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Scene View's resolution: read from a game's sources, remembered per game (F-050). */
class PreviewResolutionTest {

    @TempDir
    Path dir;

    private void source(String text) throws IOException {
        Path file = Files.createDirectories(dir.resolve("core/src/main/java/com/example")).resolve("Game.java");
        Files.writeString(file, text);
    }

    @Test
    void readsLiteralAssignmentsFromTheSources() throws IOException {
        source("""
                class Game { void configure(EngineConfig config) {
                    config.virtualWidth = 480;   // a comment
                    config.virtualHeight = 270;
                    config.pixelsPerUnit = 32f;
                }}""");
        PreviewResolution resolution = PreviewResolution.fromSources(dir);
        assertThat(resolution).isEqualTo(new PreviewResolution(480, 270, 32f));
        assertThat(resolution.worldWidth(1f)).isEqualTo(15f);
        assertThat(resolution.worldHeight(2f)).isEqualTo(270f / 32f * 2f);
    }

    @Test
    void computedValuesAndMissingSourcesKeepTheDefaults() throws IOException {
        assertThat(PreviewResolution.fromSources(dir)).isEqualTo(PreviewResolution.DEFAULT);
        source("class Game { void c(EngineConfig config) { config.virtualWidth = hd ? 1920 : 320; } }");
        assertThat(PreviewResolution.fromSources(dir)).isEqualTo(PreviewResolution.DEFAULT);
        assertThatThrownBy(() -> new PreviewResolution(0, 180, 16f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theWorkspaceRemembersAResolutionPerGame() throws IOException {
        WorkspaceStore store = new WorkspaceStore(dir.resolve("workspace.json"));
        Path game = dir.resolve("demos/my-game");
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty().addRecent(dir)
                .withPreviewResolution(game, new PreviewResolution(640, 360, 16f));
        store.save(state);
        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.previewResolution(game)).isEqualTo(new PreviewResolution(640, 360, 16f));
        assertThat(loaded.previewResolution(dir.resolve("other"))).isNull();
        assertThat(loaded.recentProjects()).hasSize(1);
        // adding a recent project keeps the resolutions
        assertThat(loaded.addRecent(dir.resolve("x")).previewResolution(game)).isNotNull();

        Files.writeString(store.file(), """
                {"schemaVersion": 1, "recentProjects": [], "previewResolutions": {"a": {"virtualWidth": "x"}}}""");
        assertThat(store.load().previewResolutions()).isEmpty();
        assertThat(List.of(store.load())).hasSize(1);
    }
}
