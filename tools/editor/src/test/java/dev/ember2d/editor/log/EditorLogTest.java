package dev.ember2d.editor.log;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.Log;
import dev.ember2d.core.LogConfig;
import dev.ember2d.core.LogLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EditorLogTest {

    private static final Clock UTC = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path dir;

    @AfterEach
    void reset() {
        LogConfig.resetToDefaults();
    }

    private static SessionInfo info() {
        return new SessionInfo("test", "21", "Windows 11", "", "");
    }

    private static List<String> names(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private Path oldLog(String text, String time) throws IOException {
        Path file = dir.resolve("editor.log");
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(LocalDateTime.parse(time).toInstant(ZoneOffset.UTC)));
        return file;
    }

    @Test
    void startWritesHeaderAndLinesAndCloseDetaches() throws IOException {
        Path file;
        try (EditorLog log = EditorLog.start(dir, info(), false, UTC, EditorLog.LIMIT)) {
            file = log.file();
            Log.get("editor.task").info("task line");
            Log.get("editor.scene").debug("hidden debug line");
        }
        Log.get("editor.task").info("after close");
        String text = Files.readString(file);
        assertThat(text).contains("Ember2D Editor test session started").contains("Java 21; Windows 11")
                .contains("[editor.task] task line").doesNotContain("hidden debug line")
                .doesNotContain("after close");
    }

    @Test
    void verboseWritesDebugLines() throws IOException {
        Path file;
        try (EditorLog log = EditorLog.start(dir, info(), true, UTC, EditorLog.LIMIT)) {
            file = log.file();
            Log.get("editor.scene").debug("shown debug line");
            log.setVerbose(false);
            assertThat(LogConfig.levelOf("editor.scene")).isEqualTo(LogLevel.INFO);
        }
        assertThat(Files.readString(file)).contains("shown debug line");
    }

    @Test
    void previousLogIsRenamedByItsTime() throws IOException {
        oldLog("old session", "2026-12-07T09:30:15");
        try (EditorLog log = EditorLog.start(dir, info(), false, UTC, EditorLog.LIMIT)) {
            assertThat(Files.readString(log.file())).doesNotContain("old session");
        }
        assertThat(names(dir)).containsExactly("editor-20261207-093015.log", "editor.log");
        assertThat(Files.readString(dir.resolve("editor-20261207-093015.log"))).isEqualTo("old session");
    }

    @Test
    void sameSecondGetsANumber() throws IOException {
        Files.writeString(dir.resolve("editor-20261207-093015.log"), "first");
        oldLog("second", "2026-12-07T09:30:15");
        assertThat(EditorLog.rotate(dir, UTC, EditorLog.KEEP)).isEmpty();
        assertThat(names(dir)).containsExactly("editor-20261207-093015-2.log", "editor-20261207-093015.log");
    }

    @Test
    void keepsTheTenNewestOldLogs() throws IOException {
        for (int i = 1; i <= 12; i++) {
            Files.writeString(dir.resolve(String.format("editor-202612%02d-000000.log", i)), "x");
        }
        Files.writeString(dir.resolve("notes.txt"), "not a log");
        EditorLog.rotate(dir, UTC, EditorLog.KEEP);
        List<String> left = names(dir);
        assertThat(left).hasSize(11).contains("notes.txt", "editor-20261212-000000.log", "editor-20261203-000000.log")
                .doesNotContain("editor-20261201-000000.log", "editor-20261202-000000.log");
    }

    @Test
    void sizeCapKeepsWarningsAndErrors() throws IOException {
        Path file;
        try (EditorLog log = EditorLog.start(dir, info(), false, UTC, 1000)) {
            file = log.file();
            for (int i = 0; i < 50; i++) {
                Log.get("editor").info("filler line " + i);
            }
            Log.get("editor").warn("late warning");
        }
        String text = Files.readString(file);
        assertThat(text).contains("filler line 0").doesNotContain("filler line 49").contains("late warning")
                .contains("INFO and DEBUG lines are no longer written");
    }
}
