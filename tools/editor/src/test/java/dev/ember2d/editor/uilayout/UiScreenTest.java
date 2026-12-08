package dev.ember2d.editor.uilayout;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The preview's profiles and the UI area the engine gives a game on them (F-062, decision 11). */
class UiScreenTest {

    @TempDir
    Path dir;

    @Test
    void virtualUiIsTheGameSizeAtAWholeScaleWithBars() {
        UiScreen.Area a = UiScreen.area(UiScreen.Game.DEFAULT, 1920, 1080, 0, 0, 0, 0);
        assertThat(a.width()).isEqualTo(320f);
        assertThat(a.height()).isEqualTo(180f);
        assertThat(a.scale()).isEqualTo(6f);
        assertThat(a.x()).isZero();
        UiScreen.Area phone = UiScreen.area(UiScreen.Game.DEFAULT, 2400, 1080, 100, 0, 0, 0);
        assertThat(phone.x()).as("bars of 240 px left and right").isEqualTo(240);
        assertThat(phone.screenWidth()).isEqualTo(1920);
        assertThat(phone.insetLeft()).as("the notch is inside the bar").isNegative();
        UiScreen.Area desktop = UiScreen.area(UiScreen.Game.DEFAULT, 1280, 720, 0, 0, 0, 0);
        assertThat(desktop.scale()).isEqualTo(4f);
        assertThat(desktop.y()).isZero();
        UiScreen.Area fill = UiScreen.area(new UiScreen.Game(false, 0f, 0f, "PIXEL_PERFECT_FILL", 320, 180), 2400,
                1080, 0, 0, 0, 0);
        assertThat(fill.width()).as("fill mode widens the world").isEqualTo(400f);
        UiScreen.Area smooth = UiScreen.area(new UiScreen.Game(false, 0f, 0f, "SMOOTH", 320, 180), 1000, 1000, 0,
                0, 0, 0);
        assertThat(smooth.screenWidth()).isEqualTo(1000);
        assertThat(smooth.screenHeight()).isEqualTo(563);
    }

    @Test
    void screenUiFollowsTheReferenceHeightOrTheScale() {
        UiScreen.Game reference = new UiScreen.Game(true, 0f, 720f, "PIXEL_PERFECT", 320, 180);
        for (int[] size : new int[][] {{1280, 720}, {1920, 1080}, {3840, 2160}}) {
            UiScreen.Area a = UiScreen.area(reference, size[0], size[1], 0, 0, 0, 0);
            assertThat(a.width()).as(size[0] + "x" + size[1]).isEqualTo(1280f);
            assertThat(a.height()).isEqualTo(720f);
        }
        UiScreen.Area phone = UiScreen.area(reference, 2400, 1080, 100, 0, 0, 0);
        assertThat(phone.width()).isEqualTo(1600f);
        assertThat(phone.insetLeft()).isEqualTo(100f / 1.5f);
        UiScreen.Area scaled = UiScreen.area(new UiScreen.Game(true, 2f, 720f, "PIXEL_PERFECT", 320, 180), 1920,
                1080, 0, 0, 0, 0);
        assertThat(scaled.width()).as("uiScale wins").isEqualTo(960f);
        UiScreen.Area plain = UiScreen.area(new UiScreen.Game(true, 0f, 0f, "PIXEL_PERFECT", 320, 180), 1920, 1080,
                0, 0, 0, 0);
        assertThat(plain.width()).as("density 1 on a desktop monitor").isEqualTo(1920f);
    }

    @Test
    void profilesTurnToPortraitWithTheirNotch() {
        UiScreen.Profile p = UiScreen.PHONE.portrait();
        assertThat(p.width()).isEqualTo(1080);
        assertThat(p.height()).isEqualTo(2400);
        assertThat(p.insetTop()).isEqualTo(100);
        assertThat(p.insetLeft()).isZero();
        assertThat(UiScreen.profile("tablet")).isEqualTo(UiScreen.TABLET);
        assertThat(UiScreen.profile("nope")).isEqualTo(UiScreen.DESKTOP);
        assertThat(UiScreen.PROFILES).extracting(UiScreen.Profile::id)
                .containsExactly("desktop", "desktop1080", "fullscreen", "phone", "tablet", "free");
    }

    @Test
    void theGameSettingsComeFromItsSources() throws IOException {
        Path src = dir.resolve("core/src/main/java/demo");
        Files.createDirectories(src);
        Files.writeString(src.resolve("Game.java"), """
                class Game { void configure(EngineConfig config) {
                    config.uiMode = UiMode.SCREEN;
                    config.uiReferenceHeight = 720f;
                    config.virtualWidth = 480;
                    config.renderMode = RenderMode.SMOOTH;
                } }""");
        assertThat(UiScreen.fromSources(dir)).isEqualTo(new UiScreen.Game(true, 0f, 720f, "SMOOTH", 480, 180));
        assertThat(UiScreen.fromSources(dir.resolve("missing"))).isEqualTo(UiScreen.Game.DEFAULT);
    }
}
