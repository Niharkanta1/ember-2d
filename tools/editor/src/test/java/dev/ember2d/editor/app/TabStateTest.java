package dev.ember2d.editor.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The state shown in a Map, Autotile or Animation tab's title. */
class TabStateTest {

    @Test
    void demoTabsSayTheirEditsAreNotSaved() {
        assertThat(EditorApplication.tabState(false, null, true)).isEmpty();
        assertThat(EditorApplication.tabState(true, null, false)).isEqualTo(" (read-only)");
        assertThat(EditorApplication.tabState(false, "demo", false)).isEqualTo(" (demo)");
        assertThat(EditorApplication.tabState(false, "demo", true)).isEqualTo(" (demo, not saved)");
        assertThat(EditorApplication.tabState(true, "demo", true)).as("read-only wins").isEqualTo(" (read-only)");
    }
}
