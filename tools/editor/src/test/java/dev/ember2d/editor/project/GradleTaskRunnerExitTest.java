package dev.ember2d.editor.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A task counts as running until its exit code is recorded, so nobody reads a null exit code for a task that ended
 * (the Build panel called a good Windows build failed that way). Runs a real child process: a stand-in
 * {@code gradle-wrapper.jar} compiled here.
 */
class GradleTaskRunnerExitTest {

    private static final String WRAPPER = """
            package org.gradle.wrapper;
            public class GradleWrapperMain {
                public static void main(String[] args) throws Exception {
                    String task = String.join(" ", args);
                    if (task.contains(":desktop:")) {   // a child that keeps the output open, as an adb server can
                        new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                                System.getProperty("java.class.path"), "org.gradle.wrapper.Holder")
                                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                        System.out.println("started a holder");
                        System.exit(0);
                    }
                    for (int i = 0; i < 4000; i++) {
                        System.out.println("BUILD line " + i + " of a long Gradle log that takes a while to read");
                    }
                    System.exit(task.contains(":android:") ? 3 : 0);
                }
            }
            """;

    private static final String HOLDER = """
            package org.gradle.wrapper;
            public class Holder {
                public static void main(String[] args) throws Exception {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("user.dir"),
                            "holder.pid"), Long.toString(ProcessHandle.current().pid()));
                    Thread.sleep(15_000);
                }
            }
            """;

    @TempDir
    Path root;

    private ProjectInspector.Inspection project;
    private ProjectInspector.GameProject game;

    @BeforeEach
    void wrapper() throws IOException {
        Path src = root.resolve("src/org/gradle/wrapper");
        Files.createDirectories(src);
        Files.writeString(src.resolve("GradleWrapperMain.java"), WRAPPER);
        Files.writeString(src.resolve("Holder.java"), HOLDER);
        Path classes = root.resolve("classes");
        Files.createDirectories(classes);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        assertThat(javac.run(null, null, null, "-d", classes.toString(), src.resolve("GradleWrapperMain.java")
                .toString(), src.resolve("Holder.java").toString())).isZero();
        Path jar = root.resolve("gradle/wrapper/gradle-wrapper.jar");
        Files.createDirectories(jar.getParent());
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            for (String name : List.of("GradleWrapperMain", "Holder")) {
                out.putNextEntry(new JarEntry("org/gradle/wrapper/" + name + ".class"));
                out.write(Files.readAllBytes(classes.resolve("org/gradle/wrapper/" + name + ".class")));
                out.closeEntry();
            }
        }
        game = new ProjectInspector.GameProject("my-game", root.resolve("demos/my-game"), true);
        project = new ProjectInspector.Inspection(root, true, List.of(), List.of(game));
    }

    @Test
    void theExitCodeIsKnownAsSoonAsTheTaskStopsRunning() throws Exception {
        for (int run = 0; run < 3; run++) {
            try (GradleTaskRunner runner = new GradleTaskRunner()) {
                runner.runRelease(project, game, run == 2 ? ":android:bundleRelease" : ":core:test");
                long deadline = System.nanoTime() + 60_000_000_000L;
                while (runner.isRunning() && System.nanoTime() < deadline) {
                    Thread.onSpinWait();
                }
                Integer exit = runner.exitCode();   // read right after isRunning turned false
                assertThat(exit).as("exit code when the task stopped running (run " + run + ")")
                        .isEqualTo(run == 2 ? 3 : 0);
                List<String> lines = runner.outputLines();
                assertThat(lines.get(lines.size() - 1)).isEqualTo("Gradle task exited with code " + exit + ".");
                assertThat(lines).anyMatch(l -> l.startsWith("BUILD line 3999 "));
            }
        }
    }

    @Test
    void cleanRunsGradleCleanForEachModuleTheGameHas() throws IOException {
        Files.createDirectories(game.root().resolve("core"));
        Files.writeString(game.root().resolve("core/build.gradle"), "");
        Files.createDirectories(game.root().resolve("android"));
        Files.writeString(game.root().resolve("android/build.gradle"), "");
        assertThat(GradleTaskRunner.cleanArguments(project, game))
                .containsExactly(":demos:my-game:core:clean", ":demos:my-game:android:clean");
    }

    @Test
    void aChildThatKeepsTheOutputOpenDoesNotKeepTheTaskRunning() throws Exception {
        Path pid = root.resolve("holder.pid");
        try (GradleTaskRunner runner = new GradleTaskRunner()) {
            runner.runRelease(project, game, ":desktop:packageWinX64");
            long start = System.nanoTime();
            while (runner.isRunning() && System.nanoTime() - start < 20_000_000_000L) {
                Thread.sleep(20);
            }
            double seconds = (System.nanoTime() - start) / 1e9;
            assertThat(runner.isRunning()).isFalse();
            assertThat(runner.exitCode()).isZero();
            assertThat(seconds).as("ended within the grace time, not when the holder exits after 15 s")
                    .isLessThan(8);
            assertThat(runner.outputLines()).contains("started a holder");
        } finally {
            for (int i = 0; i < 100 && !Files.exists(pid); i++) {
                Thread.sleep(50);
            }
            if (Files.exists(pid)) {
                ProcessHandle.of(Long.parseLong(Files.readString(pid, StandardCharsets.UTF_8).trim()))
                        .ifPresent(ProcessHandle::destroyForcibly);
            }
        }
    }
}
