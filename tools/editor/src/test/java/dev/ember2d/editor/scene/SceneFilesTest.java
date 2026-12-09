package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A game's scene files (F-070): listing, IDs, names, clashes, rename, delete and code references. */
class SceneFilesTest {

    @TempDir
    Path game;

    Path assets() {
        return game.resolve("core/assets");
    }

    Path write(String rel) throws IOException {
        Path f = assets().resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, "{\"version\": 1, \"entities\": []}");
        return f;
    }

    @Test
    void theListHasMainFirstThenEveryFileByIdWithItsManifestState() throws IOException {
        assertThat(SceneFiles.list(assets(), Set.of())).isEmpty();
        write("scenes/town.scene.json");
        write("scenes/main.scene.json");
        write("scenes/levels/forest.scene.json");
        write("scenes/notes.json");
        List<SceneFiles.Entry> list = SceneFiles.list(assets(), Set.of("scene.main", "scene.town"));
        assertThat(list).extracting(SceneFiles.Entry::id)
                .containsExactly("scene.main", "scene.levels.forest", "scene.town");
        assertThat(list).extracting(SceneFiles.Entry::inManifest).containsExactly(true, false, true);
        assertThat(SceneFiles.nameOf(assets(), list.get(1).file())).isEqualTo("levels/forest");
        assertThat(SceneFiles.idOf(assets(), list.get(1).file())).isEqualTo("scene.levels.forest");
    }

    @Test
    void aGameOpensAtItsLastSceneElseMainElseTheFirstElseANewMain() throws IOException {
        Path fallback = assets().resolve("scenes/main.scene.json");
        assertThat(SceneFiles.startFile(List.of(), "scene.cave", fallback)).isEqualTo(fallback);
        Path cave = write("scenes/cave.scene.json");
        Path town = write("scenes/town.scene.json");
        List<SceneFiles.Entry> two = SceneFiles.list(assets(), Set.of());
        assertThat(SceneFiles.startFile(two, null, fallback)).isEqualTo(cave.toAbsolutePath().normalize());
        assertThat(SceneFiles.startFile(two, "scene.town", fallback)).isEqualTo(town.toAbsolutePath().normalize());
        Path main = write("scenes/main.scene.json");
        List<SceneFiles.Entry> three = SceneFiles.list(assets(), Set.of());
        assertThat(SceneFiles.startFile(three, "scene.gone", fallback)).isEqualTo(main.toAbsolutePath().normalize());
    }

    @Test
    void namesAreLowerCaseWordsInOptionalFolders() {
        assertThat(SceneFiles.nameProblem("forest")).isNull();
        assertThat(SceneFiles.nameProblem("levels/forest-2_b")).isNull();
        assertThat(SceneFiles.nameProblem("")).isEqualTo("Enter a name.");
        assertThat(SceneFiles.nameProblem("Forest")).contains("lower-case");
        assertThat(SceneFiles.nameProblem("a b")).contains("lower-case");
        assertThat(SceneFiles.nameProblem("levels//forest")).contains("lower-case");
        assertThat(SceneFiles.nameProblem("../x")).contains("lower-case");
        assertThat(SceneFiles.nameProblem("/x")).contains("start or end");
        assertThat(SceneFiles.idFor("levels/forest")).isEqualTo("scene.levels.forest");
        assertThat(SceneFiles.fileFor(assets(), "levels/forest"))
                .isEqualTo(assets().resolve("scenes/levels/forest.scene.json").toAbsolutePath().normalize());
    }

    @Test
    void aTakenFileOrIdIsRefusedAndClashesAreFound() throws IOException {
        write("scenes/a.b.scene.json");
        List<SceneFiles.Entry> list = SceneFiles.list(assets(), Set.of());
        assertThat(SceneFiles.nameProblem(assets(), "a.b", list)).contains("lower-case");
        assertThat(SceneFiles.nameProblem(assets(), "a/b", list)).contains("already has the ID scene.a.b");
        assertThat(SceneFiles.nameProblem(assets(), "c", list)).isNull();
        write("scenes/c.scene.json");
        assertThat(SceneFiles.nameProblem(assets(), "c", list)).contains("already exists");
        write("scenes/a/b.scene.json");
        assertThat(SceneFiles.clashes(SceneFiles.list(assets(), Set.of()))).containsOnlyKeys("scene.a.b");
    }

    @Test
    void renameMovesIntoFoldersAndDeleteUsesTheRecycleBin() throws IOException {
        Path town = write("scenes/town.scene.json");
        Path moved = SceneFiles.rename(assets(), town, "areas/village");
        assertThat(moved).isRegularFile().hasContent("{\"version\": 1, \"entities\": []}");
        assertThat(town).doesNotExist();
        write("scenes/cave.scene.json");
        assertThatThrownBy(() -> SceneFiles.rename(assets(), moved, "cave")).hasMessageContaining("already exists");
        List<Path> trashed = new ArrayList<>();
        SceneFiles.delete(moved, trashed::add);
        assertThat(trashed).containsExactly(moved);
        assertThatThrownBy(() -> SceneFiles.delete(assets().resolve("scenes/none.scene.json"), trashed::add))
                .hasMessageContaining("missing");
    }

    @Test
    void codeReferencesAreStringLiteralsWithTheirLines() throws IOException {
        Path src = game.resolve("core/src/main/java/com/example/Town.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, """
                class Town {
                    static final String NEXT = "scene.forest";
                    String other = "scene.forest2";
                    // scene.forest in a comment without quotes
                    void go() { replace("scene.forest"); }
                }
                """);
        assertThat(SceneFiles.codeReferences(game, "scene.forest"))
                .extracting(SceneFiles.CodeReference::line).containsExactly(2, 5);
        assertThat(SceneFiles.codeReferences(game, "scene.forest").get(0).text())
                .isEqualTo("static final String NEXT = \"scene.forest\";");
        assertThat(SceneFiles.codeReferences(game.resolve("missing"), "scene.forest")).isEmpty();
        assertThat(SceneFiles.supportsPlayScene(game)).isFalse();
        Files.writeString(src.resolveSibling("Game.java"), "class Game { void c() { config.sceneForFile = x; } }");
        assertThat(SceneFiles.supportsPlayScene(game)).isTrue();
    }
}
