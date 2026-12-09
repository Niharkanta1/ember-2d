package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GradleTaskRunnerTest {

    @TempDir
    Path tempDirectory;

    @Test
    void endMessageNamesTheTaskAndKeepsTheLastFortyLinesOfAFailure() {
        List<String> output = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            output.add("line " + i);
        }
        assertThat(GradleTaskRunner.endMessage(":demo:run", 0, false, Duration.ofMillis(2500), output))
                .isEqualTo("Task finished: :demo:run (2.5 s)");
        assertThat(GradleTaskRunner.endMessage(":demo:run", 1, true, Duration.ofSeconds(1), output))
                .startsWith("Task cancelled: :demo:run (exit code 1");
        String failed = GradleTaskRunner.endMessage(":demo:run", 1, false, Duration.ofSeconds(3), output);
        assertThat(failed).startsWith("Task failed: :demo:run (exit code 1, 3.0 s); last output lines:")
                .contains("    line 11").contains("    line 50").doesNotContain("line 10" + System.lineSeparator());
        assertThat(failed.lines().count()).isEqualTo(1 + GradleTaskRunner.FAILURE_LINES);
    }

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
    void desktopRunPassesAnInitScriptOnlyWhenGiven() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject("demo-lighting",
                tempDirectory.resolve("demos/demo-lighting"));
        Path script = tempDirectory.resolve("play copy/play-edits.init.gradle");

        assertThat(GradleTaskRunner.desktopArguments(game, null))
                .containsExactly(":demos:demo-lighting:desktop:run");
        assertThat(GradleTaskRunner.desktopArguments(game, script))
                .containsExactly("--init-script", script.toAbsolutePath().normalize().toString(),
                        ":demos:demo-lighting:desktop:run");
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
    void releaseTargetsRunTheirGradleTaskForTheSelectedGameOnly() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.GameProject other = new ProjectInspector.GameProject(
                "other-game", tempDirectory.resolve("demos/other-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.releaseArguments(project, game, ":android:bundleRelease"))
                .containsExactly(":demos:my-game:android:bundleRelease");
        assertThat(GradleTaskRunner.releaseArguments(project, game, ":desktop:packageMacM1"))
                .containsExactly(":demos:my-game:desktop:packageMacM1");
        assertThatThrownBy(() -> GradleTaskRunner.releaseArguments(project, other, ":core:test"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GradleTaskRunner.releaseArguments(project, game, ":core:test -Px=y"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GradleTaskRunner().runRelease(project, game, ":core:test"))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Gradle wrapper jar is missing");
    }

    @Test
    void androidInstallRunsInstallDebugOnOneDevice() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "demo-input", tempDirectory.resolve("demos/demo-input"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.installArguments(project, game))
                .containsExactly(":demos:demo-input:android:installDebug");
        assertThat(GradleTaskRunner.androidSerial("emulator-5554")).containsExactly(
                java.util.Map.entry("ANDROID_SERIAL", "emulator-5554"));
        assertThat(GradleTaskRunner.androidSerial("192.168.1.5:5555")).containsValue("192.168.1.5:5555");
        assertThatThrownBy(() -> GradleTaskRunner.androidSerial("x; rm")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GradleTaskRunner().installAndroid(project, game, "emulator-5554"))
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

    @Test
    void tiledTypesRunsTheGamesTiledTypesTask() {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.GameProject other = new ProjectInspector.GameProject(
                "other-game", tempDirectory.resolve("demos/other-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.tiledTypesArguments(project, game))
                .containsExactly(":demos:my-game:core:tiledTypes");
        assertThatThrownBy(() -> GradleTaskRunner.tiledTypesArguments(project, other))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void prefabOutputsRunManifestTiledTypesAndSchemaInOneGradleRun() throws IOException {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "my-game", tempDirectory.resolve("demos/my-game"), true);
        ProjectInspector.Inspection project = new ProjectInspector.Inspection(
                tempDirectory, true, List.of(), List.of(game));

        assertThat(GradleTaskRunner.prefabOutputArguments(project, game, true, true)).containsExactly(
                ":tools:asset-tools:assetManifest", "-Pgame=my-game", ":demos:my-game:core:tiledTypes",
                ":demos:my-game:core:componentSchema");
        assertThat(GradleTaskRunner.prefabOutputArguments(project, game, false, false))
                .containsExactly(":demos:my-game:core:componentSchema");

        assertThat(GradleTaskRunner.hasTiledTypes(game)).isFalse();
        java.nio.file.Files.createDirectories(game.root().resolve("core"));
        java.nio.file.Files.copy(Path.of(System.getProperty("user.dir")).resolve(
                "../new-game/templates/blank/core/build.gradle.tmpl").normalize(), game.root().resolve("core/build.gradle"));
        assertThat(GradleTaskRunner.hasTiledTypes(game)).as("games made by newGame have the task").isTrue();
    }
}
