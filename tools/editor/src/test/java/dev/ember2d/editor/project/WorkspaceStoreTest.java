package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceStoreTest {

    @TempDir
    Path tempDirectory;

    @Test
    void missingFileLoadsAnEmptyWorkspace() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));

        assertThat(store.load()).isEqualTo(WorkspaceStore.WorkspaceState.empty());
    }

    @Test
    void saveAndLoadRoundTripRecentProjects() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path projectRoot = tempDirectory.resolve("ember-project");
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty().addRecent(projectRoot);

        store.save(state);

        assertThat(store.load()).isEqualTo(state);
    }

    @Test
    void tiledPathRoundTripsAndIsKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty().withTiledPath(" C:/Tiled/tiled.exe ");
        assertThat(state.tiledPath()).isEqualTo("C:/Tiled/tiled.exe");
        state = state.addRecent(tempDirectory.resolve("game"));
        assertThat(state.tiledPath()).as("kept by addRecent").isEqualTo("C:/Tiled/tiled.exe");

        store.save(state);

        assertThat(store.load()).isEqualTo(state);
        assertThat(WorkspaceStore.WorkspaceState.empty().withTiledPath("  ").tiledPath()).isNull();
    }

    @Test
    void autotileTilesetsRoundTripAndAreKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path table = tempDirectory.resolve("game/assets/tiles/cave.autotile.json");
        Path tsx = tempDirectory.resolve("game/assets/maps/cave.tsx");
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty()
                .withAutotileTileset(table, tsx)
                .withTiledPath("tiled")
                .addRecent(tempDirectory.resolve("game"));
        assertThat(state.autotileTileset(table)).isEqualTo(tsx.toAbsolutePath().normalize());

        store.save(state);

        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded).isEqualTo(state);
        assertThat(loaded.autotileTileset(table)).isEqualTo(tsx.toAbsolutePath().normalize());
        assertThat(loaded.withAutotileTileset(table, null).autotileTileset(table)).isNull();
        assertThat(WorkspaceStore.WorkspaceState.empty().autotileTilesets()).isEmpty();
    }

    @Test
    void addingAProjectMovesItToTheFrontWithoutDuplicates() {
        Path first = tempDirectory.resolve("first");
        Path second = tempDirectory.resolve("second");
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty()
                .addRecent(first)
                .addRecent(second)
                .addRecent(first);

        assertThat(state.recentProjects()).extracting(WorkspaceStore.RecentProject::root)
                .containsExactly(first.toAbsolutePath().normalize(), second.toAbsolutePath().normalize());
    }

    @Test
    void removingAProjectUsesItsNormalizedRoot() {
        Path first = tempDirectory.resolve("first");
        Path second = tempDirectory.resolve("second");
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty()
                .addRecent(first)
                .addRecent(second);

        WorkspaceStore.WorkspaceState updated = state.removeRecent(first.resolve("."));

        assertThat(updated.recentProjects()).extracting(WorkspaceStore.RecentProject::root)
                .containsExactly(second.toAbsolutePath().normalize());
    }

    @Test
    void corruptWorkspaceIsReportedAndPreserved() throws IOException {
        Path file = tempDirectory.resolve("workspace.json");
        String corruptContent = "{not valid json";
        Files.writeString(file, corruptContent);
        WorkspaceStore store = new WorkspaceStore(file);

        assertThatThrownBy(store::load).isInstanceOf(IOException.class).hasMessageContaining(file.toString());
        assertThat(Files.readString(file)).isEqualTo(corruptContent);
    }

    @Test
    void unsupportedSchemaIsReported() throws IOException {
        Path file = tempDirectory.resolve("workspace.json");
        Files.writeString(file, "{\"schemaVersion\":2,\"recentProjects\":[]}");
        WorkspaceStore store = new WorkspaceStore(file);

        assertThatThrownBy(store::load).isInstanceOf(IOException.class).hasMessageContaining("schema version");
    }
}
