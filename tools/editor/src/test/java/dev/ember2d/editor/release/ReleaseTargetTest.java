package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Gradle arguments and output discovery per target (F-066). */
class ReleaseTargetTest {

    @TempDir
    Path game;

    @Test
    void eachTargetRunsTheF020Task() {
        assertThat(ReleaseTarget.TEST.gradleArguments(":demos:my-game")).containsExactly(":demos:my-game:core:test");
        assertThat(ReleaseTarget.WIN_X64.gradleArguments(":demos:my-game")).containsExactly(":demos:my-game:desktop:packageWinX64");
        assertThat(ReleaseTarget.LINUX_X64.gradleArguments(":demos:g")).containsExactly(":demos:g:desktop:packageLinuxX64");
        assertThat(ReleaseTarget.MAC_X64.gradleArguments(":demos:g")).containsExactly(":demos:g:desktop:packageMacX64");
        assertThat(ReleaseTarget.MAC_M1.gradleArguments(":demos:g")).containsExactly(":demos:g:desktop:packageMacM1");
        assertThat(ReleaseTarget.ANDROID_DEBUG_APK.gradleArguments(":demos:g")).containsExactly(":demos:g:android:assembleDebug");
        assertThat(ReleaseTarget.ANDROID_RELEASE_APK.gradleArguments(":demos:g"))
                .containsExactly(":demos:g:android:assembleRelease");
        assertThat(ReleaseTarget.ANDROID_BUNDLE.gradleArguments(":demos:g")).containsExactly(":demos:g:android:bundleRelease");
        for (ReleaseTarget t : ReleaseTarget.values()) {
            assertThat(t.gradleArguments(":demos:g")).containsExactly(":demos:g" + t.gameTask());
        }
        assertThat(ReleaseTarget.byFolderName("android-bundle")).isEqualTo(ReleaseTarget.ANDROID_BUNDLE);
        assertThat(ReleaseTarget.ANDROID_DEBUG_APK.release()).isFalse();
        assertThat(ReleaseTarget.ANDROID_BUNDLE.checklist()).contains("Signed with the upload key (for Google Play)");
    }

    Path file(String rel, long ageMs) throws IOException {
        Path p = game.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, rel);
        Files.setLastModifiedTime(p, FileTime.fromMillis(System.currentTimeMillis() - ageMs));
        return p;
    }

    @Test
    void outputsAreTheNewFilesAtTheF020PathsWithTheMappingForAndroidReleases() throws IOException {
        Path zip = file("desktop/build/construo/dist/my-demo-winX64.zip", 0);
        file("desktop/build/construo/dist/my-demo-linuxX64.zip", 0);
        file("desktop/build/construo/dist/old-winX64.zip", 60_000);
        Path aab = file("android/build/outputs/bundle/release/android-release.aab", 0);
        Path mapping = file("android/build/outputs/mapping/release/mapping.txt", 0);
        Path apk = file("android/build/outputs/apk/debug/android-debug.apk", 0);
        Instant since = Instant.now().minusSeconds(10);
        assertThat(ReleaseTarget.WIN_X64.findOutputs(game, since)).containsExactly(zip);
        assertThat(ReleaseTarget.WIN_X64.findOutputs(game, null)).hasSize(2);
        assertThat(ReleaseTarget.ANDROID_BUNDLE.findOutputs(game, since)).containsExactly(aab, mapping);
        assertThat(ReleaseTarget.ANDROID_DEBUG_APK.findOutputs(game, since)).containsExactly(apk);
        assertThat(ReleaseTarget.ANDROID_RELEASE_APK.findOutputs(game, since)).as("no APK: no mapping either").isEmpty();
        assertThat(ReleaseTarget.MAC_M1.findOutputs(game, since)).isEmpty();
        assertThat(ReleaseTarget.TEST.findOutputs(game, since)).isEmpty();
    }
}
