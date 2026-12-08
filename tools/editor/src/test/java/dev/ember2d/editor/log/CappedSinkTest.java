package dev.ember2d.editor.log;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.LogLevel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CappedSinkTest {

    @Test
    void dropsInfoAndDebugPastTheLimitWithOneNote() {
        List<String> lines = new ArrayList<>();
        CappedSink sink = new CappedSink((level, category, message, error) -> lines.add(level + " " + message), 100);
        sink.write(LogLevel.INFO, "editor", "one", null);
        sink.write(LogLevel.INFO, "editor", "x".repeat(80), null);
        sink.write(LogLevel.INFO, "editor", "dropped", null);
        sink.write(LogLevel.DEBUG, "editor", "dropped too", null);
        sink.write(LogLevel.ERROR, "editor", "kept error", new IllegalStateException());
        sink.write(LogLevel.WARN, "editor", "kept warning", null);
        assertThat(lines).hasSize(5);
        assertThat(lines.get(2)).startsWith("WARN The log reached");
        assertThat(lines).contains("ERROR kept error", "WARN kept warning")
                .noneMatch(l -> l.contains("dropped"));
        assertThat(sink.written()).isGreaterThan(100);
    }
}
