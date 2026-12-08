package dev.ember2d.editor.log;

import dev.ember2d.core.Log;
import dev.ember2d.core.LogConfig;
import dev.ember2d.core.LogLevel;
import dev.ember2d.core.LogSink;
import dev.ember2d.desktop.FileLogSink;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * The editor's session log (F-069, decision 1A): {@code editor.log} in the log folder for this session; the previous
 * one is renamed {@code editor-<yyyyMMdd-HHmmss>.log} and the 10 newest old logs are kept. INFO and DEBUG stop after
 * 20 MB. Attached to {@link LogConfig} so every {@code Log.get("editor.…")} line goes to the file and the console.
 */
public final class EditorLog implements AutoCloseable {

    /** Old session logs kept. */
    static final int KEEP = 10;
    /** Size after which INFO and DEBUG lines are dropped. */
    static final long LIMIT = 20L * 1024 * 1024;
    private static final String CURRENT = "editor.log";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final List<String> CATEGORIES = List.of("editor", "editor.project", "editor.scene",
            "editor.prefab", "editor.map", "editor.animation", "editor.assets", "editor.task", "editor.play",
            "editor.link", "editor.ui");

    private final Path file;
    private final FileLogSink fileSink;
    private final LogSink sink;

    private EditorLog(Path file, FileLogSink fileSink, LogSink sink) {
        this.file = file;
        this.fileSink = fileSink;
        this.sink = sink;
    }

    /** The default log folder: {@code ~/.ember2d/editor/logs}. */
    public static Path defaultDirectory() {
        return Path.of(System.getProperty("user.home"), ".ember2d", "editor", "logs");
    }

    /**
     * Rotates old logs, opens {@code editor.log}, attaches it and writes the session header.
     *
     * @throws IOException when the folder or file cannot be created (the editor then runs without a file log)
     */
    public static EditorLog start(Path logDir, SessionInfo info, boolean verbose) throws IOException {
        return start(logDir, info, verbose, Clock.systemDefaultZone(), LIMIT);
    }

    static EditorLog start(Path logDir, SessionInfo info, boolean verbose, Clock clock, long limit)
            throws IOException {
        Files.createDirectories(logDir);
        List<String> notes = rotate(logDir, clock, KEEP);
        Path file = logDir.resolve(CURRENT);
        FileLogSink fileSink;
        try {
            fileSink = FileLogSink.open(file);
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
        EditorLog log = new EditorLog(file, fileSink, new CappedSink(fileSink, limit));
        LogConfig.addSink(log.sink);
        log.setVerbose(verbose);
        Log editor = Log.get("editor");
        editor.info("Ember2D Editor " + info.editorVersion() + " session started");
        editor.info("Java " + info.java() + "; " + info.os());
        editor.info("Log: " + file.toAbsolutePath());
        for (String note : notes) {
            editor.warn(note);
        }
        return log;
    }

    public Path file() {
        return file;
    }

    /** DEBUG for the editor's categories, or INFO. */
    public void setVerbose(boolean verbose) {
        for (String category : CATEGORIES) {
            LogConfig.setLevel(category, verbose ? LogLevel.DEBUG : LogLevel.INFO);
        }
    }

    /** Logs the screen and GL lines once the window exists. */
    public static void logDisplay(String screen, String gl) {
        Log.get("editor").info("Screen " + screen + "; GL " + gl);
    }

    @Override
    public void close() {
        LogConfig.removeSink(sink);
        fileSink.close();
    }

    /**
     * Renames {@code editor.log} with its last-modified time and deletes old logs past {@code keep}. Returns notes about
     * files it could not move or delete (they are left as they are).
     */
    static List<String> rotate(Path logDir, Clock clock, int keep) throws IOException {
        List<String> notes = new ArrayList<>();
        Path current = logDir.resolve(CURRENT);
        if (Files.isRegularFile(current)) {
            FileTime modified = Files.getLastModifiedTime(current);
            LocalDateTime time = LocalDateTime.ofInstant(modified.toInstant(), clock.getZone() == null
                    ? ZoneId.systemDefault() : clock.getZone());
            String base = "editor-" + time.format(STAMP);
            Path target = logDir.resolve(base + ".log");
            for (int n = 2; Files.exists(target); n++) {
                target = logDir.resolve(base + "-" + n + ".log");
            }
            try {
                Files.move(current, target);
            } catch (IOException e) {
                notes.add("Could not keep the previous log (" + e.getMessage() + "); appending to it.");
            }
        }
        List<Path> old;
        try (Stream<Path> files = Files.list(logDir)) {
            old = files.filter(p -> {
                String name = p.getFileName().toString();
                return name.startsWith("editor-") && name.endsWith(".log");
            }).sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed()).toList();
        }
        for (int i = keep; i < old.size(); i++) {
            try {
                Files.delete(old.get(i));
            } catch (IOException e) {
                notes.add("Could not delete the old log " + old.get(i).getFileName() + ": " + e.getMessage());
            }
        }
        return notes;
    }
}
