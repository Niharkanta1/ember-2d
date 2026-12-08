package dev.ember2d.editor.log;

import dev.ember2d.core.Log;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Logs each Problems line once, when it appears; again only after it went away and came back (F-069). */
public final class ProblemLog {

    private static final Log LOG = Log.get("editor");

    private Set<String> shown = Set.of();

    public void update(List<String> current) {
        Set<String> now = new HashSet<>(current);
        if (now.equals(shown)) {
            return;
        }
        for (String line : current) {
            if (!shown.contains(line)) {
                LOG.warn("Problem: " + line);
            }
        }
        shown = now;
    }
}
