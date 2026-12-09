package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Kept releases: copy, SHA-256, release.json, verify, checklist, no overwrite (F-066). */
class ReleaseStoreTest {

    @TempDir
    Path game;

    List<Path> outputs() throws IOException {
        Path dir = Files.createDirectories(game.resolve("android/build/outputs"));
        return List.of(Files.writeString(dir.resolve("android-release.aab"), "bundle"),
                Files.writeString(dir.resolve("mapping.txt"), "a -> b"));
    }

    @Test
    void recordsCopiesWithChecksumsAndReadsThemBack() throws IOException {
        ReleaseRecord r = ReleaseStore.record(game, ReleaseTarget.ANDROID_BUNDLE, outputs(), "0.2.0",
                new GitState("abc1234", true), Instant.parse("2026-12-09T15:04:05.123Z"));
        assertThat(r.folder()).isEqualTo(game.resolve("releases/0.2.0/android-bundle"));
        assertThat(Files.readString(r.folder().resolve("android-release.aab"))).isEqualTo("bundle");
        assertThat(r.sha256()).containsEntry("android-release.aab",
                "sha256:" + ReleaseStore.sha256(outputs().get(0)));
        String json = Files.readString(r.folder().resolve(ReleaseStore.RECORD));
        assertThat(json).contains("\"version\": \"0.2.0\"", "\"versionCode\": 200", "\"target\": \"android-bundle\"",
                "\"time\": \"2026-12-09T15:04:05Z\"", "\"commit\": \"abc1234\"", "\"dirty\": true",
                "\"Signed with the upload key (for Google Play)\": false");
        ReleaseRecord back = ReleaseStore.read(r.folder());
        assertThat(back).isEqualTo(r);
        assertThat(ReleaseStore.list(game)).containsExactly(r);
        assertThat(ReleaseStore.verify(r)).isEmpty();
    }

    @Test
    void knownSha256() throws IOException {
        Path f = Files.writeString(game.resolve("abc.txt"), "abc");
        assertThat(ReleaseStore.sha256(f)).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void verifyFindsChangedAndMissingFilesAndNothingIsOverwritten() throws IOException {
        List<Path> out = outputs();
        ReleaseRecord first = ReleaseStore.record(game, ReleaseTarget.ANDROID_BUNDLE, out, "0.2.0", GitState.UNKNOWN,
                Instant.parse("2026-12-09T10:00:00Z"));
        ReleaseRecord second = ReleaseStore.record(game, ReleaseTarget.ANDROID_BUNDLE, out, "0.2.0", GitState.UNKNOWN,
                Instant.parse("2026-12-09T11:00:00Z"));
        assertThat(second.folder().getFileName().toString()).isEqualTo("android-bundle-2");
        assertThat(ReleaseStore.list(game)).containsExactly(second, first);
        Files.writeString(first.folder().resolve("android-release.aab"), "changed");
        Files.delete(first.folder().resolve("mapping.txt"));
        assertThat(ReleaseStore.verify(first)).containsExactly("android-release.aab: checksum differs",
                "mapping.txt: missing");
        assertThatThrownBy(() -> ReleaseStore.record(game, ReleaseTarget.WIN_X64, List.of(), "0.2.0", GitState.UNKNOWN,
                Instant.now())).hasMessageContaining("No files");
    }

    @Test
    void checklistIsSavedKeepingUnknownFieldsAndUnreadableRecordsAreListed() throws IOException {
        ReleaseRecord r = ReleaseStore.record(game, ReleaseTarget.WIN_X64, List.of(Files.writeString(
                game.resolve("g-winX64.zip"), "zip")), "1.0.0", GitState.UNKNOWN, Instant.parse("2026-12-09T10:00:00Z"));
        Path json = r.folder().resolve(ReleaseStore.RECORD);
        Files.writeString(json, Files.readString(json).replace("\"dirty\": false,", "\"dirty\": false,\n  \"notes\": {\"a\": [1, true, null, \"x\"]},"));
        Map<String, Boolean> ticks = new LinkedHashMap<>(r.checklist());
        ticks.put("Starts and shows the first scene", true);
        ReleaseRecord saved = ReleaseStore.saveChecklist(r, ticks);
        assertThat(ReleaseStore.read(r.folder()).checklist()).isEqualTo(saved.checklist());
        assertThat(saved.checklistSummary()).isEqualTo("1/" + ticks.size());
        assertThat(Files.readString(json)).contains("\"notes\": {\"a\": [1, true, null, \"x\"]}");
        Path broken = Files.createDirectories(game.resolve("releases/1.0.0/mac-m1"));
        Files.writeString(broken.resolve(ReleaseStore.RECORD), "{ nope");
        assertThat(ReleaseStore.list(game)).anySatisfy(x -> assertThat(x.problem()).isNotNull());
        assertThat(ReleaseStore.safe("1.0/../x")).isEqualTo("1.0_.._x");
    }
}
