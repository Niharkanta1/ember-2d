package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a build leaves behind is deleted; its result stays unless it was copied into releases/ (F-066 amendment). */
class BuildCleanupTest {

    @TempDir
    Path game;

    @BeforeEach
    void buildFolders() throws IOException {
        for (String f : new String[] {
                "desktop/build/construo/jdk/winX64.zip", "desktop/build/construo/jdk/winX64/bin/java.exe",
                "desktop/build/construo/runtime-image/lib/modules", "desktop/build/construo/winX64/game.exe",
                "desktop/build/construo/linuxX64/game", "desktop/build/construo/roast-exe/roast.exe",
                "desktop/build/construo/roast-zip/roast.zip", "desktop/build/construo/dist/game-winX64.zip",
                "desktop/build/tmp/unzipJdkWinX64/jdk/release", "desktop/build/tmp/compileJava/previous",
                "desktop/build/release-jar/game.jar", "desktop/build/classes/java/main/A.class",
                "android/build/intermediates/dex/classes.dex", "android/build/tmp/kotlin/x",
                "android/build/outputs/apk/debug/android-debug.apk", "core/build/libs/core.jar",
                "core/assets/manifest.json", "releases/0.1.0/win-x64/game-winX64.zip"}) {
            Path p = game.resolve(f);
            Files.createDirectories(p.getParent());
            Files.write(p, new byte[1000]);
        }
        game.resolve("desktop/build/construo/jdk/winX64/bin/java.exe").toFile().setReadOnly();   // as jlink leaves
    }

    @Test
    void aDesktopPackageOfABuiltInDemoKeepsOnlyItsZip() {
        BuildCleanup.Result r = BuildCleanup.afterBuild(game, ReleaseTarget.WIN_X64, false);
        assertThat(r.problems()).isEmpty();
        for (String gone : new String[] {"desktop/build/construo/jdk", "desktop/build/construo/runtime-image",
                "desktop/build/construo/winX64", "desktop/build/construo/linuxX64", "desktop/build/construo/roast-exe",
                "desktop/build/construo/roast-zip", "desktop/build/tmp/unzipJdkWinX64", "desktop/build/release-jar"}) {
            assertThat(game.resolve(gone)).as(gone).doesNotExist();
        }
        for (String kept : new String[] {"desktop/build/construo/dist/game-winX64.zip",
                "desktop/build/tmp/compileJava/previous", "desktop/build/classes/java/main/A.class",
                "android/build/intermediates/dex/classes.dex", "core/build/libs/core.jar", "core/assets/manifest.json",
                "releases/0.1.0/win-x64/game-winX64.zip"}) {
            assertThat(game.resolve(kept)).as(kept).exists();
        }
        assertThat(r.bytes()).isEqualTo(9 * 1000);
        assertThat(r.summary()).isEqualTo("Cleaned up 9 KB of build files.");
    }

    @Test
    void aKeptReleaseAlsoLosesItsBuildCopy() {
        BuildCleanup.afterBuild(game, ReleaseTarget.WIN_X64, true);
        assertThat(game.resolve("desktop/build/construo/dist")).doesNotExist();
        assertThat(game.resolve("releases/0.1.0/win-x64/game-winX64.zip")).exists();
        assertThat(game.resolve("desktop/build/classes/java/main/A.class")).exists();
    }

    @Test
    void anAndroidBuildKeepsItsOutputsUnlessTheyWereKept() {
        BuildCleanup.afterBuild(game, ReleaseTarget.ANDROID_DEBUG_APK, false);
        assertThat(game.resolve("android/build/intermediates")).doesNotExist();
        assertThat(game.resolve("android/build/tmp")).doesNotExist();
        assertThat(game.resolve("android/build/outputs/apk/debug/android-debug.apk")).exists();
        assertThat(game.resolve("desktop/build/construo/jdk/winX64.zip")).exists();

        BuildCleanup.afterBuild(game, ReleaseTarget.ANDROID_DEBUG_APK, true);
        assertThat(game.resolve("android/build/outputs")).doesNotExist();
        assertThat(game.resolve("android/build")).isDirectory();
    }

    @Test
    void testsAndMissingFoldersLeaveEverything() throws IOException {
        assertThat(BuildCleanup.afterBuild(game, ReleaseTarget.TEST, true).removed()).isEmpty();
        Path empty = Files.createDirectories(game.resolve("other-game"));
        BuildCleanup.Result r = BuildCleanup.afterBuild(empty, ReleaseTarget.MAC_M1, true);
        assertThat(r.removed()).isEmpty();
        assertThat(r.summary()).isEqualTo("No build files to clean up.");
    }

    @Test
    void sizesReadWell() {
        assertThat(BuildCleanup.size(2048)).isEqualTo("2 KB");
        assertThat(BuildCleanup.size(47L * 1024 * 1024)).isEqualTo("47 MB");
        assertThat(BuildCleanup.size(1100L * 1024 * 1024)).isEqualTo("1.1 GB");
    }
}
