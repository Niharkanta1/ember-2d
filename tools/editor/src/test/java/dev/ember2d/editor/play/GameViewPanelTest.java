package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Game panel's picture placement and mouse mapping, and the remembered play targets (F-071). */
class GameViewPanelTest {

    @Test
    void fitLetterboxesAndOneToOneCentres() {
        float[] fit = GameViewPanel.imageRect(800, 400, 1280, 720, true);
        assertThat(fit[0]).isCloseTo(44.444f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(fit[1]).isCloseTo(0f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(fit[2]).isCloseTo(711.111f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(fit[3]).isCloseTo(400f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(GameViewPanel.imageRect(800, 600, 400, 300, false)).containsExactly(200f, 150f, 400f, 300f);
    }

    @Test
    void mousePositionsBecomeGamePixelsFromTheTopLeft() {
        // the frame (640x360) is drawn at (100, 50), 320x180 on screen: half size
        assertThat(GameViewPanel.toGame(100, 50, 100, 50, 320, 180, 640, 360)).containsExactly(0f, 0f);
        assertThat(GameViewPanel.toGame(260, 140, 100, 50, 320, 180, 640, 360)).containsExactly(320f, 180f);
        assertThat(GameViewPanel.toGame(420, 230, 100, 50, 320, 180, 640, 360)).containsExactly(640f, 360f);
    }

    @Test
    void playSettingsRememberDockedAndTheLastDevicesPerGame(@TempDir Path temp) throws IOException {
        Path file = temp.resolve("play.json");
        PlaySettings s = PlaySettings.load(file);
        assertThat(s.docked()).isTrue();
        Path game = temp.resolve("demos/demo-input");
        s.setDocked(false);
        s.rememberEmulator(game, "ember-api23");
        s.rememberPhone(game, "f69c3330");
        PlaySettings back = PlaySettings.load(file);
        assertThat(back.docked()).isFalse();
        assertThat(back.emulator(game)).isEqualTo("ember-api23");
        assertThat(back.phone(game)).isEqualTo("f69c3330");
        assertThat(back.phone(temp.resolve("other"))).isNull();
        Files.writeString(file, "{ broken");
        assertThat(PlaySettings.load(file).docked()).isTrue();
        PlaySettings unsaved = PlaySettings.load(null);
        unsaved.setDocked(false);
        assertThat(unsaved.docked()).isFalse();
    }
}
