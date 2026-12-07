package dev.ember2d.editor.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The current problem messages, collected once per frame so the Problems panel, its tab title and
 * the status bar report the same count (F-044).
 */
record ProblemSummary(List<String> messages) {

    ProblemSummary {
        messages = List.copyOf(messages);
    }

    /** Keeps candidate messages in order, skipping null and blank entries. */
    static ProblemSummary collect(List<String> candidates) {
        List<String> messages = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                messages.add(candidate);
            }
        }
        return new ProblemSummary(messages);
    }

    int count() {
        return messages.size();
    }
}
