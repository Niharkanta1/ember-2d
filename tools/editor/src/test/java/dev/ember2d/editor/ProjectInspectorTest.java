package dev.ember2d.editor;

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
        Files.createDirectories(tempDirectory.resolve("demos/not-a-game/desktop"));
        Files.writeString(tempDirectory.resolve("demos/not-a-game/desktop/build.gradle"), "");

        ProjectInspector.Inspection inspection = new ProjectInspector().inspect(tempDirectory);

        assertThat(inspection.supported()).isTrue();
        assertThat(inspection.problems()).isEmpty();
        assertThat(inspection.games()).extracting(ProjectInspector.GameProject::name)
                .containsExactly("demo-one", "demo-two");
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
