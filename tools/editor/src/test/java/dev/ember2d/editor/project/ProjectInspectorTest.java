package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectInspectorTest {

    @TempDir
    Path tempDirectory;

    @Test
    void recognizesRepositoryAndDiscoversSupportedGames() throws IOException {
        createRepositoryRoot();
        createGame("demo-one");
        createGame("demo-two");
        createGame("my-game");
        Files.createDirectories(tempDirectory.resolve("demos/not-a-game/desktop"));
        Files.writeString(tempDirectory.resolve("demos/not-a-game/desktop/build.gradle"), "");

        ProjectInspector.Inspection inspection = new ProjectInspector().inspect(tempDirectory);

        assertThat(inspection.supported()).isTrue();
        assertThat(inspection.problems()).isEmpty();
        assertThat(inspection.games()).extracting(ProjectInspector.GameProject::name)
                .containsExactly("demo-one", "demo-two", "my-game");
    }

    @Test
    void reportsMissingRepositoryMarkersForUnsupportedRoot() throws IOException {
        Path root = tempDirectory.resolve("not-ember2d");
        Files.createDirectories(root);

        ProjectInspector.Inspection inspection = new ProjectInspector().inspect(root);

        assertThat(inspection.supported()).isFalse();
        assertThat(inspection.problems()).anyMatch(problem -> problem.contains("Gradle settings file"));
        assertThat(inspection.problems()).anyMatch(problem -> problem.contains("Ember2D core module"));
    }

    @Test
    void marksOnlyGamesWithTheExactNewGameMarkerAsGenerated() throws IOException {
        createRepositoryRoot();
        createGame("my-game");
        createGame("demo-user-game");
        Files.writeString(tempDirectory.resolve("settings.gradle"),
                "// my-game (created by newGame, F-027)\n"
                        + "include 'demos:my-game:core'\n"
                        + "// demo-user-game (created by newGame, F-027)\n"
                        + "include 'demos:demo-user-game:core'\n");

        ProjectInspector.Inspection inspection = new ProjectInspector().inspect(tempDirectory);

        assertThat(inspection.games()).filteredOn(ProjectInspector.GameProject::generatedByNewGame)
                .extracting(ProjectInspector.GameProject::name)
                .containsExactly("my-game");
    }

    @Test
    void newGameGamesInProjectsAreListedAfterTheDemosWithTheirGradlePath() throws IOException {
        createRepositoryRoot();
        createGame("demo-one");
        write("projects/forest-run/core/build.gradle");
        write("projects/forest-run/desktop/build.gradle");
        Files.writeString(tempDirectory.resolve("settings.gradle"),
                "// forest-run (created by newGame, F-027)\ninclude 'projects:forest-run:core'\n");

        ProjectInspector.Inspection inspection = new ProjectInspector().inspect(tempDirectory);

        assertThat(inspection.games()).extracting(ProjectInspector.GameProject::gradlePath)
                .containsExactly(":demos:demo-one", ":projects:forest-run");
        assertThat(inspection.games().get(1).generatedByNewGame()).isTrue();
        assertThat(inspection.games().get(1).builtInDemo()).isFalse();
    }

    @Test
    void builtInDemosAreRecognizedByTheirDemoPrefix() {
        assertThat(new ProjectInspector.GameProject("demo-platformer", tempDirectory).builtInDemo()).isTrue();
        assertThat(new ProjectInspector.GameProject("my-game", tempDirectory, true).builtInDemo()).isFalse();
        assertThat(new ProjectInspector.GameProject("my-demo-game", tempDirectory, true).builtInDemo()).isFalse();
    }

    private void createRepositoryRoot() throws IOException {
        write("settings.gradle");
        write("build.gradle");
        write("gradle/wrapper/gradle-wrapper.jar");
        write("gradle/wrapper/gradle-wrapper.properties");
        write("ember-core/build.gradle");
        write("tools/new-game/build.gradle");
        Files.createDirectories(tempDirectory.resolve("demos"));
    }

    private void createGame(String name) throws IOException {
        write("demos/" + name + "/core/build.gradle");
        write("demos/" + name + "/desktop/build.gradle");
    }

    private void write(String relativePath) throws IOException {
        Path file = tempDirectory.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "");
    }
}
