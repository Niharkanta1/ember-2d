package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GradleTaskRunnerTest {

    @TempDir
    Path tempDirectory;

    @Test
    void buildsDirectJavaArgumentsWithoutShellInterpolation() {
        Path java = Path.of("C:\\Program Files\\Java\\bin\\java.exe");
        Path wrapperJar = Path.of("D:\\Game Projects\\ember2d\\gradle\\wrapper\\gradle-wrapper.jar");
        List<String> arguments = List.of(
                ":tools:new-game:newGame",
                "-PgameName=my-game",
                "-PgameTitle=King & Queen");

        List<String> command = GradleTaskRunner.buildCommand(java, wrapperJar, arguments);

        assertThat(command).containsExactly(
                java.toString(),
                "-classpath",
                wrapperJar.toString(),
                "org.gradle.wrapper.GradleWrapperMain",
                "--no-daemon",
                "--console=plain",
                ":tools:new-game:newGame",
                "-PgameName=my-game",
                "-PgameTitle=King & Queen");
        assertThat(command).doesNotContain("cmd.exe");
    }

    @Test
    void acceptsGeneratedGameNamesFromProjectInspection() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"));
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThatThrownBy(() -> new GradleTaskRunner().runDesktop(project, game))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Gradle wrapper jar is missing");
    }

    @Test
    void manifestUpdateRunsAssetManifestForTheSelectedGame() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.GameProject other = new ProjectInspector.GameProject(
                "other-game", tempDirectory.resolve("demos/other-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.manifestArguments(project, game))
                .containsExactly(":tools:asset-tools:assetManifest", "-Pgame=my-game");
        assertThatThrownBy(() -> GradleTaskRunner.manifestArguments(project, other))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GradleTaskRunner().updateManifest(project, game))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Gradle wrapper jar is missing");
    }

    @Test
    void makeClipsPassesOnlyTheOptionsGiven() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.makeClipsArguments(project, game, " gfx/hero ", "", null, " "))
                .containsExactly(":tools:asset-tools:makeClips", "-Pgame=my-game", "-Pfrom=gfx/hero");
        assertThat(GradleTaskRunner.makeClipsArguments(project, game, "gfx/hero", "hero2", "32x32", "0.08"))
                .containsExactly(":tools:asset-tools:makeClips", "-Pgame=my-game", "-Pfrom=gfx/hero",
                        "-Pname=hero2", "-Pframe=32x32", "-Pduration=0.08");
        assertThatThrownBy(() -> GradleTaskRunner.makeClipsArguments(project, game, " ", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("from");
    }

    @Test
    void componentSchemaRunsTheGamesSchemaTask() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.GameProject other = new ProjectInspector.GameProject(
                "other-game", tempDirectory.resolve("demos/other-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.componentSchemaArguments(project, game))
                .containsExactly(":demos:my-game:core:componentSchema");
        assertThatThrownBy(() -> GradleTaskRunner.componentSchemaArguments(project, other))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
