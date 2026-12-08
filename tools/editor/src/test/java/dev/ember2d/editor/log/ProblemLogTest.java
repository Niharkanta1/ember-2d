package dev.ember2d.editor.log;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.LogConfig;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProblemLogTest {

    private final List<String> lines = new ArrayList<>();
    private final dev.ember2d.core.LogSink sink = (level, category, message, error) -> lines.add(level + " " + message);

    @BeforeEach
    void attach() {
        LogConfig.addSink(sink);
    }

    @AfterEach
    void detach() {
        LogConfig.removeSink(sink);
    }

    @Test
    void logsEachLineOnceUntilItComesBack() {
        ProblemLog log = new ProblemLog();
        log.update(List.of("a"));
        log.update(List.of("a"));
        log.update(List.of("a", "b"));
        log.update(List.of("b"));
        log.update(List.of("a", "b"));
        assertThat(lines).containsExactly("WARN Problem: a", "WARN Problem: b", "WARN Problem: a");
    }
}
