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
    void uiSettingsRoundTripAndUnknownValuesUseDefaults() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        WorkspaceStore.UiSettings ui = WorkspaceStore.UiSettings.DEFAULTS.withTheme("light").withScale(125)
                .withPanels(List.of("World", "Inspector")).withVerboseLog(true);
        store.save(WorkspaceStore.WorkspaceState.empty().withUi(ui).addRecent(tempDirectory));
        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.ui()).isEqualTo(ui);
        assertThat(loaded.recentProjects()).hasSize(1);

        store.save(WorkspaceStore.WorkspaceState.empty());
        assertThat(Files.readString(store.file())).doesNotContain("\"ui\"");
        assertThat(store.load().ui()).isEqualTo(WorkspaceStore.UiSettings.DEFAULTS);

        Files.writeString(store.file(), """
                { "schemaVersion": 1, "recentProjects": [],
                  "ui": { "theme": "purple", "scale": 333, "panels": "World", "verboseLog": "yes" } }""");
        WorkspaceStore.UiSettings odd = store.load().ui();
        assertThat(odd.theme()).isEqualTo("dark");
        assertThat(odd.scale()).isEqualTo(100);
        assertThat(odd.panels()).isNull();
        assertThat(odd.verboseLog()).isFalse();
    }

    @Test
    void uiLayoutPreviewsRoundTripPerGameAndAreKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path game = tempDirectory.resolve("demos/demo-ui-layout");
        WorkspaceStore.UiLayoutPreview phone = new WorkspaceStore.UiLayoutPreview("phone", true, "de", 1024, 600);
        store.save(WorkspaceStore.WorkspaceState.empty().withUiLayoutPreview(game, phone)
                .withUi(WorkspaceStore.UiSettings.DEFAULTS.withScale(125)).withTiledPath("tiled")
                .withSceneViewLighting(game, WorkspaceStore.SceneViewLighting.DEFAULTS).addRecent(tempDirectory));
        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.uiLayoutPreview(game)).isEqualTo(phone);
        assertThat(loaded.uiLayoutPreview(tempDirectory)).isEqualTo(WorkspaceStore.UiLayoutPreview.DEFAULTS);
        assertThat(Files.readString(store.file())).contains("\"uiLayoutPreviews\"");

        Files.writeString(store.file(), """
                { "schemaVersion": 1, "recentProjects": [],
                  "uiLayoutPreviews": { "g": { "profile": 3, "portrait": "yes", "freeWidth": 1 }, "h": 7 } }""");
        WorkspaceStore.UiLayoutPreview odd = store.load().uiLayoutPreviews().get("g");
        assertThat(odd).isEqualTo(new WorkspaceStore.UiLayoutPreview("desktop", false, "", 64, 720));
        assertThat(store.load().uiLayoutPreviews()).doesNotContainKey("h");
    }

    @Test
    void theLastScenePerGameRoundTripsAndIsKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path game = tempDirectory.resolve("demos/demo-scenes");
        store.save(WorkspaceStore.WorkspaceState.empty().withLastScene(game, "scene.forest")
                .withUi(WorkspaceStore.UiSettings.DEFAULTS.withScale(125)).withTiledPath("tiled")
                .withUiLayoutPreview(game, WorkspaceStore.UiLayoutPreview.DEFAULTS)
                .withSceneViewLighting(game, WorkspaceStore.SceneViewLighting.DEFAULTS).addRecent(tempDirectory));
        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.lastScene(game)).contains("scene.forest");
        assertThat(loaded.lastScene(tempDirectory)).isEmpty();
        assertThat(Files.readString(store.file())).contains("\"lastScenes\"");
        assertThat(loaded.withLastScene(game, null).lastScene(game)).as("forgotten").isEmpty();

        Files.writeString(store.file(), """
                { "schemaVersion": 1, "recentProjects": [], "lastScenes": { "g": 3, "h": "scene.cave" } }""");
        assertThat(store.load().lastScenes()).containsOnlyKeys("h");   // a bad value is dropped
    }

    @Test
    void sceneViewParticlesRoundTripsPerGameAndDefaultsToOff() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path game = tempDirectory.resolve("demos/demo-particles");
        WorkspaceStore.SceneViewLighting on = new WorkspaceStore.SceneViewLighting(false, true, null, true);
        store.save(WorkspaceStore.WorkspaceState.empty().withSceneViewLighting(game, on));
        assertThat(store.load().sceneViewLighting(game).particles()).isTrue();
        assertThat(Files.readString(store.file())).contains("\"sceneViewParticles\": true");
        assertThat(WorkspaceStore.SceneViewLighting.DEFAULTS.particles()).isFalse();
        assertThat(new WorkspaceStore.SceneViewLighting(true, true, null).particles()).isFalse();

        Files.writeString(store.file(), """
                { "schemaVersion": 1, "recentProjects": [],
                  "sceneViewLighting": { "g": { "sceneViewParticles": "yes" } } }""");
        assertThat(store.load().sceneViewLighting().get("g").particles()).isFalse();   // a bad value: off
    }

    @Test
    void sceneViewLightingRoundTripsPerGameAndIsKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path game = tempDirectory.resolve("demos/demo-lighting");
        Path other = tempDirectory.resolve("demos/other");
        WorkspaceStore.SceneViewLighting lit = new WorkspaceStore.SceneViewLighting(true, false,
                List.of("world", "lighting", "overlay"));
        store.save(WorkspaceStore.WorkspaceState.empty().withSceneViewLighting(game, lit)
                .withSceneViewLighting(other, new WorkspaceStore.SceneViewLighting(false, true, List.of()))
                .withTiledPath("tiled"));
        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.sceneViewLighting(game)).isEqualTo(lit);
        assertThat(loaded.sceneViewLighting(other).layers()).isNull();   // empty = the derived layers
        assertThat(loaded.sceneViewLighting(tempDirectory.resolve("none")))
                .isEqualTo(WorkspaceStore.SceneViewLighting.DEFAULTS);
        assertThat(loaded.withUi(WorkspaceStore.UiSettings.DEFAULTS.withScale(125)).addRecent(tempDirectory)
                .withTiledPath(null).sceneViewLighting(game)).isEqualTo(lit);
        assertThat(Files.readString(store.file())).contains("\"sceneViewLighting\"", "\"lightGizmos\"",
                "\"lightingLayers\"");

        Files.writeString(store.file(), """
                { "schemaVersion": 1, "recentProjects": [],
                  "sceneViewLighting": { "g": { "sceneViewLighting": "yes", "lightGizmos": 3,
                                                "lightingLayers": [ "world", 4, "" ] }, "h": 5 } }""");
        WorkspaceStore.WorkspaceState odd = store.load();
        assertThat(odd.sceneViewLighting()).containsOnlyKeys("g");
        assertThat(odd.sceneViewLighting().get("g"))
                .isEqualTo(new WorkspaceStore.SceneViewLighting(false, true, List.of("world")));
    }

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
    void asmGraphPositionsRoundTripAndAreKeptByOtherChanges() throws IOException {
        WorkspaceStore store = new WorkspaceStore(tempDirectory.resolve("workspace.json"));
        Path asm = tempDirectory.resolve("game/core/assets/anim/hero.asm.json");
        java.util.Map<String, float[]> positions = new java.util.LinkedHashMap<>();
        positions.put("idle", new float[] {40f, 40f});
        positions.put("run", new float[] {220f, 40.4f});
        WorkspaceStore.WorkspaceState state = WorkspaceStore.WorkspaceState.empty()
                .withAsmGraphPositions(asm, positions)
                .withTiledPath("tiled")
                .withAutotileTileset(tempDirectory.resolve("t.autotile.json"), tempDirectory.resolve("t.tsx"))
                .addRecent(tempDirectory.resolve("game"));

        store.save(state);

        WorkspaceStore.WorkspaceState loaded = store.load();
        assertThat(loaded.asmGraphPositions(asm).keySet()).containsExactly("idle", "run");
        assertThat(loaded.asmGraphPositions(asm).get("run")).containsExactly(220f, 40f);
        assertThat(loaded.tiledPath()).isEqualTo("tiled");
        assertThat(Files.readString(store.file())).contains("asmGraphPositions");
        assertThat(loaded.withAsmGraphPositions(asm, java.util.Map.of()).asmGraphPositions(asm)).isEmpty();
        assertThat(WorkspaceStore.WorkspaceState.empty().asmGraphPositions(asm)).isEmpty();
    }

    @Test
    void anOldWorkspaceWithoutGraphPositionsLoads() throws IOException {
        Path file = tempDirectory.resolve("workspace.json");
        Files.writeString(file, "{\"schemaVersion\": 1, \"recentProjects\": [], \"asmGraphPositions\": "
                + "{\"x.asm.json\": {\"a\": [1, 2], \"bad\": [1], \"text\": \"no\"}}}");

        WorkspaceStore.WorkspaceState loaded = new WorkspaceStore(file).load();

        assertThat(loaded.asmGraphPositions(Path.of("x.asm.json").toAbsolutePath())).isEmpty();
        assertThat(loaded.asmGraphPositions().get("x.asm.json").keySet()).containsExactly("a");
        Files.writeString(file, "{\"schemaVersion\": 1, \"recentProjects\": []}");
        assertThat(new WorkspaceStore(file).load().asmGraphPositions()).isEmpty();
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
