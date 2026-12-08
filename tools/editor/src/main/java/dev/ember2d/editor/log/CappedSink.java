package dev.ember2d.editor.log;

import dev.ember2d.core.LogLevel;
import dev.ember2d.core.LogSink;

/**
 * Passes lines to another sink until about {@code limit} characters were written; then drops DEBUG and INFO lines
 * (with one note saying so) and keeps WARN and ERROR (F-069).
 */
final class CappedSink implements LogSink {

    private final LogSink target;
    private final long limit;
    private long written;
    private boolean noted;

    CappedSink(LogSink target, long limit) {
        this.target = target;
        this.limit = limit;
    }

    @Override
    public synchronized void write(LogLevel level, String category, String message, Throwable error) {
        boolean important = level == LogLevel.ERROR || level == LogLevel.WARN;
        if (written >= limit && !important) {
            if (!noted) {
                noted = true;
                target.write(LogLevel.WARN, "editor", "The log reached " + limit / (1024 * 1024)
                        + " MB; INFO and DEBUG lines are no longer written this session.", null);
            }
            return;
        }
        written += 40 + category.length() + (message == null ? 0 : message.length()) + (error == null ? 0 : 2000);
        target.write(level, category, message, error);
    }

    synchronized long written() {
        return written;
    }
}
