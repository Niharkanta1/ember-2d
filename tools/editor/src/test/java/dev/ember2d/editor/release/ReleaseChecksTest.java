package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.health.BuildChecks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pre-flight before a build (F-066). */
class ReleaseChecksTest {

    static final Path REPO = Path.of("../..").toAbsolutePath().normalize();
    static final BuildChecks.Result SDK_OK = new BuildChecks.Result(List.of(),
            List.of("Java: C:/jdk", "Android SDK: D:/Android/SDK (from local.properties sdk.dir)."));
    static final BuildChecks.Result NO_SDK = new BuildChecks.Result(List.of(),
            List.of("Java: C:/jdk", "Warning: no Android SDK (local.properties sdk.dir, ANDROID_HOME or "
                    + "ANDROID_SDK_ROOT). Android builds will fail; desktop builds work."));
    static final SigningPresence SIGNED = new SigningPresence(Set.copyOf(SigningPresence.KEYS), true);

    @TempDir
    Path repo;

    Path game(String... modules) throws IOException {
        Path g = repo.resolve("demos/g");
        for (String m : modules) {
            Files.createDirectories(g.resolve(m));
            Files.writeString(g.resolve(m).resolve("build.gradle"), "");
        }
        return g;
    }

    void version(String v) throws IOException {
        Files.writeString(repo.resolve("build.gradle"), "allprojects {\n    group = 'x'\n    version = '" + v + "'\n}\n");
    }

    List<ReleaseCheck> run(ReleaseTarget t, Path game, BuildChecks.Result pre, int health, int unsaved, GitState git,
            SigningPresence s) {
        return ReleaseChecks.run(new ReleaseChecks.Inputs(repo, game, t, pre, health, unsaved, git, s));
    }

    static ReleaseCheck.Status status(List<ReleaseCheck> checks, String name) {
        return checks.stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow().status();
    }

    @Test
    void versionCodeFollowsTheGamesBuildFileRule() throws IOException {
        assertThat(ReleaseChecks.versionCode("0.1.0")).isEqualTo(100);
        assertThat(ReleaseChecks.versionCode("1.2.3")).isEqualTo(10203);
        assertThat(ReleaseChecks.versionCode("0.1.0-SNAPSHOT")).isEqualTo(100);
        assertThat(ReleaseChecks.versionCode("1.100.0")).isNull();
        assertThat(ReleaseChecks.versionCode("1.2")).isNull();
        String build = Files.readString(REPO.resolve("demos/demo-audio/android/build.gradle"));
        assertThat(build).as("the rule this mirrors").contains("return major * 10000 + minor * 100 + patch")
                .contains("if (minor > 99 || patch > 99)");
        assertThat(ReleaseChecks.version(REPO)).isEqualTo("0.1.0-SNAPSHOT");
    }

    @Test
    void aMissingModuleOrABadVersionFailsAndASnapshotWarnsOnReleases() throws IOException {
        Path g = game("core", "desktop");
        version("1.2.3");
        List<ReleaseCheck> android = run(ReleaseTarget.ANDROID_DEBUG_APK, g, SDK_OK, 0, 0, GitState.UNKNOWN, SIGNED);
        assertThat(status(android, "Module")).isEqualTo(ReleaseCheck.Status.FAIL);
        assertThat(ReleaseChecks.canBuild(android)).isFalse();
        List<ReleaseCheck> win = run(ReleaseTarget.WIN_X64, g, SDK_OK, 0, 0, GitState.UNKNOWN, null);
        assertThat(ReleaseChecks.canBuild(win)).isTrue();
        assertThat(win).extracting(ReleaseCheck::name).contains("Java runtime").doesNotContain("Signing", "Android SDK");
        version("1.2.3-SNAPSHOT");
        assertThat(status(run(ReleaseTarget.WIN_X64, g, SDK_OK, 0, 0, GitState.UNKNOWN, null), "Version"))
                .isEqualTo(ReleaseCheck.Status.WARN);
        assertThat(status(run(ReleaseTarget.TEST, g, SDK_OK, 0, 0, GitState.UNKNOWN, null), "Version"))
                .as("not a release").isEqualTo(ReleaseCheck.Status.PASS);
        version("1.200.0");
        assertThat(status(run(ReleaseTarget.WIN_X64, g, SDK_OK, 0, 0, GitState.UNKNOWN, null), "Version"))
                .isEqualTo(ReleaseCheck.Status.FAIL);
        Files.delete(repo.resolve("build.gradle"));
        assertThat(status(run(ReleaseTarget.WIN_X64, g, SDK_OK, 0, 0, GitState.UNKNOWN, null), "Version"))
                .isEqualTo(ReleaseCheck.Status.FAIL);
    }

    @Test
    void sdkHealthUnsavedAndGit() throws IOException {
        Path g = game("core", "desktop", "android");
        version("0.1.0");
        List<ReleaseCheck> c = run(ReleaseTarget.ANDROID_BUNDLE, g, NO_SDK, 2, 1, new GitState("abc1234", true), SIGNED);
        assertThat(status(c, "Android SDK")).isEqualTo(ReleaseCheck.Status.FAIL);
        assertThat(status(c, "Project Health")).isEqualTo(ReleaseCheck.Status.FAIL);
        assertThat(status(c, "Unsaved")).isEqualTo(ReleaseCheck.Status.WARN);
        assertThat(status(c, "Commit")).isEqualTo(ReleaseCheck.Status.WARN);
        assertThat(status(c, "Signing")).isEqualTo(ReleaseCheck.Status.PASS);
        assertThat(c.stream().filter(k -> k.name().equals("Android SDK")).findFirst().orElseThrow().message())
                .startsWith("no Android SDK");
        List<ReleaseCheck> ok = run(ReleaseTarget.ANDROID_BUNDLE, g, SDK_OK, 0, 0, new GitState("abc1234", false), SIGNED);
        assertThat(ok).allMatch(k -> k.status() == ReleaseCheck.Status.PASS);
        List<ReleaseCheck> noJava = run(ReleaseTarget.TEST, g, new BuildChecks.Result(List.of("Java not found"),
                List.of()), 0, 0, GitState.UNKNOWN, null);
        assertThat(status(noJava, "Prerequisites")).isEqualTo(ReleaseCheck.Status.FAIL);
    }
}
