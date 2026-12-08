package dev.ember2d.editor.health;

import dev.ember2d.editor.assets.Opener;

/**
 * One Project Health row (F-055).
 *
 * @param opener how to open its source, or null when there is nothing to open
 */
public record HealthItem(Group group, String message, String file, Opener opener) {

    /** The panel's groups, in display order. */
    public enum Group {
        MISSING_ID("Missing IDs"),
        MISSING_REGION("Missing regions"),
        MISSING_FILE("Missing files"),
        UNREADABLE("Unreadable files"),
        SCHEMA("Component schema"),
        BUILD("Build prerequisites"),
        UNUSED("Not used by data files (code may still load them)");

        public final String title;

        Group(String title) {
            this.title = title;
        }
    }
}
