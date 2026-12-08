package dev.ember2d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.app.ScreenshotRun;
import org.junit.jupiter.api.Test;

class EditorMainArgsTest {

    @Test
    void noArgumentsIsANormalStart() {
        assertThat(EditorMain.screenshotRun(new String[0])).isNull();
    }

    @Test
    void screenshotNeedsProjectAndGame() {
        ScreenshotRun run = EditorMain.screenshotRun(
                new String[] {"--screenshot", "shots", "--project", ".", "--game", "demo-platformer"});
        assertThat(run.folder().isAbsolute()).isTrue();
        assertThat(run.folder().getFileName().toString()).isEqualTo("shots");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "shots"}))
                .hasMessageContaining("--project and --game");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--screenshot", "--project", "."}))
                .hasMessageContaining("--screenshot needs a value");
        assertThatThrownBy(() -> EditorMain.screenshotRun(new String[] {"--fast"}))
                .hasMessageContaining("Unknown argument");
    }
}
