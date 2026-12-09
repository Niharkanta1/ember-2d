package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DemoPlayCopyTest {

    @TempDir
    Path temp;

    private final EcsSceneDocumentStore store = new EcsSceneDocumentStore();
    private ProjectInspector.GameProject game;
    private Path assets;
    private Path sceneFile;
    private Path tempRoot;
    private String savedScene;

    @BeforeEach
    void setUp() throws IOException {
        game = new ProjectInspector.GameProject("demo-lighting", temp.resolve("repo/demos/demo-lighting"));
        assets = GameManifest.assetsDirFor(game);
        sceneFile = EcsSceneDocumentStore.fileFor(game);
        store.save(sceneFile, EcsSceneDocument.empty());
        savedScene = Files.readString(sceneFile);
        Files.createDirectories(assets.resolve("maps"));
        Files.writeString(assets.resolve("maps/cellar.tmx"), "<map/>");
        Files.writeString(assets.resolve("manifest.json"),
                "{\"assets\": [{\"id\": \"scene.main\", \"path\": \"scenes/main.scene.json\", \"type\": \"scene\"}]}");
        tempRoot = temp.resolve("tmp/" + DemoPlayCopy.TEMP_FOLDER);
    }

    @Test
    void copiesTheAssetsWithTheEditedSceneAndLeavesTheDemoUnchanged() throws IOException {
        EcsSceneDocument edited = EcsSceneDocument.empty().addEntity();

        DemoPlayCopy.Prepared prepared = DemoPlayCopy.prepare(tempRoot, game, sceneFile, edited, store);

        assertThat(prepared.assetsDir()).isEqualTo(tempRoot.resolve("demo-lighting/assets").toAbsolutePath());
        assertThat(prepared.assetsDir().resolve("maps/cellar.tmx")).hasContent("<map/>");
        assertThat(prepared.assetsDir().resolve("manifest.json")).exists();
        assertThat(store.load(prepared.assetsDir().resolve("scenes/main.scene.json")).entities()).hasSize(1);
        assertThat(Files.readString(sceneFile)).isEqualTo(savedScene);
        assertThat(store.load(sceneFile).entities()).isEmpty();
        assertThat(prepared.initScript()).exists();
        assertThat(Files.readString(prepared.initScript(), StandardCharsets.UTF_8))
                .isEqualTo(DemoPlayCopy.initScript("demo-lighting", prepared.assetsDir()));
    }

    @Test
    void theNextPrepareReplacesTheOldCopy() throws IOException {
        DemoPlayCopy.Prepared first = DemoPlayCopy.prepare(tempRoot, game, sceneFile,
                EcsSceneDocument.empty().addEntity(), store);
        Files.writeString(first.assetsDir().resolve("stale.txt"), "old");
        Files.delete(assets.resolve("maps/cellar.tmx"));

        DemoPlayCopy.Prepared second = DemoPlayCopy.prepare(tempRoot, game, sceneFile,
                EcsSceneDocument.empty(), store);

        assertThat(second.assetsDir().resolve("stale.txt")).doesNotExist();
        assertThat(second.assetsDir().resolve("maps/cellar.tmx")).doesNotExist();
        assertThat(store.load(second.assetsDir().resolve("scenes/main.scene.json")).entities()).isEmpty();
    }

    @Test
    void deleteRemovesOnlyThatGamesCopy() throws IOException {
        DemoPlayCopy.prepare(tempRoot, game, sceneFile, EcsSceneDocument.empty(), store);
        Path other = Files.createDirectories(tempRoot.resolve("demo-materials"));

        DemoPlayCopy.delete(tempRoot, "demo-lighting");
        DemoPlayCopy.delete(tempRoot, "demo-missing");   // nothing to delete: no error
        DemoPlayCopy.delete(tempRoot, "../outside");     // not a game name: ignored

        assertThat(tempRoot.resolve("demo-lighting")).doesNotExist();
        assertThat(other).exists();
        assertThat(sceneFile).exists();
    }

    @Test
    void refusesASceneOutsideTheAssetsAndBadGameNames() throws IOException {
        Path outside = temp.resolve("elsewhere/main.scene.json");
        assertThatThrownBy(() -> DemoPlayCopy.prepare(tempRoot, game, outside, EcsSceneDocument.empty(), store))
                .isInstanceOf(IOException.class).hasMessageContaining("not in the game's assets folder");
        assertThatThrownBy(() -> DemoPlayCopy.initScript("../x", assets))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void initScriptSetsTheAssetsDirForThatGamesRunTaskInDoFirst() {
        Path dir = Path.of("C:\\Users\\O'Neil\\AppData\\Local\\Temp\\ember2d-editor-play\\demo-lighting\\assets");

        String script = DemoPlayCopy.initScript("demo-lighting", dir);

        String expectedDir = dir.toAbsolutePath().normalize().toString().replace('\\', '/').replace("'", "\\'");
        assertThat(script)
                .contains("if (p.path == ':demos:demo-lighting:desktop')")
                .contains("it.name == 'run'")
                .contains("task.doFirst {")
                .contains("task.systemProperty 'ember.assetsDir', '" + expectedDir + "'")
                .doesNotContain("\\\\");
    }

    @Test
    void playSceneScriptsStartTheRunAtASceneFile() throws IOException {
        Path script = DemoPlayCopy.playSceneScript(tempRoot, "demo-scenes", "scene.levels.forest");

        assertThat(script.getFileName().toString()).isEqualTo("play-scene.init.gradle");
        assertThat(Files.readString(script, StandardCharsets.UTF_8))
                .contains("if (p.path == ':demos:demo-scenes:desktop')")
                .contains("task.systemProperty 'ember.playScene', 'scene.levels.forest'")
                .doesNotContain("ember.assetsDir");
        assertThat(DemoPlayCopy.initScript("demo-lighting", assets, "scene.main"))
                .contains("task.systemProperty 'ember.assetsDir', '")
                .contains("task.systemProperty 'ember.playScene', 'scene.main'");
        assertThat(DemoPlayCopy.PLAY_SCENE_PROPERTY).isEqualTo("ember.playScene");
        assertThatThrownBy(() -> DemoPlayCopy.initScript("demo-scenes", null, "scene.x'; rm"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void inManifestChecksTheScenesPath() {
        GameManifest manifest = new GameManifest(assets, List.of(
                new GameManifest.Entry("scene.main", "scene", "global", "scenes/main.scene.json")));

        assertThat(DemoPlayCopy.inManifest(manifest, sceneFile)).isTrue();
        assertThat(DemoPlayCopy.inManifest(manifest, assets.resolve("scenes/other.scene.json"))).isFalse();
        assertThat(DemoPlayCopy.inManifest(new GameManifest(assets, List.of()), sceneFile)).isFalse();
        assertThat(DemoPlayCopy.inManifest(null, sceneFile)).isFalse();
    }
}
