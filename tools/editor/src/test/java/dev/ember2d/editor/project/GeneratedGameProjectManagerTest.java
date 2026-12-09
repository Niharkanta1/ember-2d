package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GeneratedGameProjectManagerTest {

    @TempDir
    Path tempDirectory;

    @Test
    void removesOnlyGeneratedSettingsBlockAndMovesProjectToRecycleBin() throws IOException {
        ProjectInspector.Inspection project = createProject("my-game", true);
        Path recycleBin = tempDirectory.resolve("recycle-bin");
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            Files.createDirectories(recycleBin);
            Files.move(directory, recycleBin.resolve(directory.getFileName()));
        });

        manager.delete(project, project.games().get(0));

        String updatedSettings = Files.readString(project.root().resolve("settings.gradle"));
        assertThat(updatedSettings).contains("rootProject.name = 'ember-2d'")
                .contains("// demo-keep (created by newGame, F-027)")
                .contains("include 'demos:demo-keep:core'")
                .doesNotContain("demos:my-game:");
        assertThat(project.games().get(0).root()).doesNotExist();
        assertThat(recycleBin.resolve("my-game")).isDirectory();
    }

    @Test
    void deletesANewGameGameFromProjects() throws IOException {
        ProjectInspector.Inspection project = createProject("projects", "forest-run", true);
        Path recycleBin = tempDirectory.resolve("recycle-bin");
        new GeneratedGameProjectManager(directory -> {
            Files.createDirectories(recycleBin);
            Files.move(directory, recycleBin.resolve(directory.getFileName()));
        }).delete(project, project.games().get(0));

        assertThat(Files.readString(project.root().resolve("settings.gradle")))
                .doesNotContain("projects:forest-run:").contains("include 'demos:demo-keep:core'");
        assertThat(recycleBin.resolve("forest-run")).isDirectory();
    }

    @Test
    void restoresSettingsAndKeepsProjectWhenRecycleBinMoveFails() throws IOException {
        ProjectInspector.Inspection project = createProject("my-game", true);
        Path settings = project.root().resolve("settings.gradle");
        String originalSettings = Files.readString(settings);
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            throw new IOException("Recycle Bin is unavailable");
        });

        assertThatThrownBy(() -> manager.delete(project, project.games().get(0)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Recycle Bin is unavailable");

        assertThat(Files.readString(settings)).isEqualTo(originalSettings);
        assertThat(project.games().get(0).root()).isDirectory();
    }

    @Test
    void refusesUnmarkedProjectsWithoutTouchingFiles() throws IOException {
        ProjectInspector.Inspection project = createProject("my-game", false);
        Path settings = project.root().resolve("settings.gradle");
        String originalSettings = Files.readString(settings);
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            throw new AssertionError("Recycle Bin must not be called for an unmarked project");
        });

        assertThatThrownBy(() -> manager.delete(project, project.games().get(0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Only projects created by newGame");

        assertThat(Files.readString(settings)).isEqualTo(originalSettings);
        assertThat(project.games().get(0).root()).isDirectory();
    }

    @Test
    void refusesDemoProjectsEvenWhenTheyHaveGeneratorMarkers() throws IOException {
        ProjectInspector.Inspection project = createProject("demo-platformer", true);
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            throw new AssertionError("Built-in demo must never be moved to the Recycle Bin");
        });

        assertThatThrownBy(() -> manager.delete(project, project.games().get(0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Built-in demo projects cannot be deleted");
        assertThat(project.games().get(0).root()).isDirectory();
    }

    @Test
    void refusesAmbiguousGeneratedSettingsWithoutTouchingProject() throws IOException {
        ProjectInspector.Inspection project = createProject("my-game", true);
        Path settings = project.root().resolve("settings.gradle");
        String originalSettings = Files.readString(settings);
        Files.writeString(settings, originalSettings + "include 'demos:my-game:custom'\n");
        String ambiguousSettings = Files.readString(settings);
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            throw new AssertionError("Recycle Bin must not be called for ambiguous settings");
        });

        assertThatThrownBy(() -> manager.delete(project, project.games().get(0)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("additional settings.gradle reference");

        assertThat(Files.readString(settings)).isEqualTo(ambiguousSettings);
        assertThat(project.games().get(0).root()).isDirectory();
    }

    @Test
    void refusesProjectPathsOutsideTheRepositoryDemosDirectory() throws IOException {
        ProjectInspector.Inspection project = createProject("my-game", true);
        Path outside = tempDirectory.resolve("outside/my-game");
        Files.createDirectories(outside);
        ProjectInspector.GameProject unsafeGame =
                new ProjectInspector.GameProject("my-game", outside, true);
        ProjectInspector.Inspection unsafeProject =
                new ProjectInspector.Inspection(project.root(), true, List.of(), List.of(unsafeGame));
        GeneratedGameProjectManager manager = new GeneratedGameProjectManager(directory -> {
            throw new AssertionError("Unsafe path must not be moved to the Recycle Bin");
        });

        assertThatThrownBy(() -> manager.delete(unsafeProject, unsafeGame))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Generated project path is missing or unsafe");
        assertThat(outside).isDirectory();
        assertThat(project.root().resolve("demos/my-game")).isDirectory();
    }

    private ProjectInspector.Inspection createProject(String name, boolean generated) throws IOException {
        return createProject("demos", name, generated);
    }

    private ProjectInspector.Inspection createProject(String folder, String name, boolean generated)
            throws IOException {
        Path repository = tempDirectory.resolve("repository");
        Path gameRoot = repository.resolve(folder).resolve(name);
        Files.createDirectories(gameRoot.resolve("core"));
        Files.createDirectories(gameRoot.resolve("desktop"));

        StringBuilder settings = new StringBuilder("rootProject.name = 'ember-2d'\n");
        if (generated) {
            settings.append("\n// ").append(name).append(" (created by newGame, F-027)\n")
                    .append("include '").append(folder).append(':').append(name).append(":core'\n")
                    .append("include '").append(folder).append(':').append(name).append(":desktop'\n")
                    .append("include '").append(folder).append(':').append(name).append(":android'\n");
        }
        settings.append("\n// demo-keep (created by newGame, F-027)\n")
                .append("include 'demos:demo-keep:core'\n");
        Files.writeString(repository.resolve("settings.gradle"), settings);

        ProjectInspector.GameProject game = new ProjectInspector.GameProject(name, gameRoot, generated);
        return new ProjectInspector.Inspection(repository, true, List.of(), List.of(game));
    }
}
