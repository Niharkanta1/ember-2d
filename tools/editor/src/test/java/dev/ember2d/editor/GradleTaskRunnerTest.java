package dev.ember2d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class GradleTaskRunnerTest {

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
}
