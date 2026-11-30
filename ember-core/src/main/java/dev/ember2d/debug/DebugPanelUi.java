package dev.ember2d.debug;

import dev.ember2d.core.PublicApi;

/** The widgets a {@link DebugPanel} can use (F-038); the dev tools draw them with Dear ImGui. */
@PublicApi
public interface DebugPanelUi {

    void text(CharSequence line);

    /** A button; true in the frame it was clicked. */
    boolean button(String label);

    /** Puts the next widget on the same line. */
    void sameLine();

    /** A checkbox; returns the value after this frame's clicks. */
    boolean checkbox(String label, boolean value);

    /** A list of items; returns the selected index after this frame's clicks (-1 for none). */
    int list(String label, String[] items, int selected);
}
