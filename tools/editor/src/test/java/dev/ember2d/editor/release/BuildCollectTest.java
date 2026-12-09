package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** After a successful build (F-066, decision 2A): New Game games keep a release, built-in demos write nothing. */
class BuildCollectTest {

    @TempDir
    Path repo;

    Path game(String name) throws IOException {
        Files.writeString(repo.resolve("build.gradle"), "allprojects {\n    version = '0.3.0'\n}\n");
        Path g = repo.resolve("demos/" + name);
        Path zip = g.resolve("desktop/build/construo/dist/" + name + "-winX64.zip");
        Files.createDirectories(zip.getParent());
        Files.writeString(zip, "zip");
        return g;
    }

    static long files(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void aGeneratedGameKeepsTheZipInReleases() throws IOException {
        Path g = game("my-game");
        BuildPanel.Result r = BuildPanel.collect(g, repo, ReleaseTarget.WIN_X64, Instant.now().minusSeconds(5), false);
        assertThat(r.problem()).isNull();
        assertThat(r.record().folder()).isEqualTo(g.resolve("releases/0.3.0/win-x64"));
        assertThat(r.record().sha256()).containsOnlyKeys("my-game-winX64.zip");
    }

    @Test
    void aBuiltInDemoWritesNothingAndHashesInPlace() throws IOException {
        Path g = game("demo-x");
        long before = files(g);
        BuildPanel.Result r = BuildPanel.collect(g, repo, ReleaseTarget.WIN_X64, Instant.now().minusSeconds(5), true);
        assertThat(r.problem()).isNull();
        assertThat(r.record()).isNull();
        assertThat(r.sha256()).hasSize(1);
        assertThat(files(g)).isEqualTo(before);
        assertThat(Files.exists(g.resolve("releases"))).isFalse();
    }

    @Test
    void noNewFileIsAProblem() throws IOException {
        Path g = game("my-game");
        BuildPanel.Result r = BuildPanel.collect(g, repo, ReleaseTarget.ANDROID_BUNDLE, Instant.now(), false);
        assertThat(r.problem()).contains("no result file");
    }

    @Test
    void anUpToDateBuildKeepsTheFileGradleDidNotRewrite() throws IOException {
        Path g = game("my-game");   // the zip is older than the build's start: Gradle found it up to date
        BuildPanel.Result r = BuildPanel.collect(g, repo, ReleaseTarget.WIN_X64, Instant.now().plusSeconds(60), false);
        assertThat(r.problem()).isNull();
        assertThat(r.record().sha256()).containsOnlyKeys("my-game-winX64.zip");
    }
}
