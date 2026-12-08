package dev.ember2d.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.HeadlessGdx;
import dev.ember2d.ui.UiToggle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The fullscreen setting (F-062): saved in the settings store; headless it is not supported and nothing switches. */
class DisplaySettingsTest {

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
    }

    @AfterEach
    void tearDown() {
        HeadlessGdx.clear();
    }

    @Test
    void theChoiceIsSavedAndHeadlessNothingSwitches() {
        EngineContext context = new EngineContext.Builder(new EngineConfig()).build();
        assertThat(DisplaySettings.supported()).as("headless is not a desktop window").isFalse();
        assertThat(DisplaySettings.savedFullscreen(context)).isFalse();

        DisplaySettings.setFullscreen(context, true);
        assertThat(DisplaySettings.savedFullscreen(context)).isTrue();
        assertThat(context.saves().settings().getBool(DisplaySettings.FULLSCREEN, false)).isTrue();
        assertThat(DisplaySettings.fullscreen()).isFalse();
        DisplaySettings.apply(context);   // a no-op without a window

        UiToggle toggle = DisplaySettings.fullscreenToggle(context);
        assertThat(toggle.supported()).isFalse();
        toggle.set(false);
        assertThat(DisplaySettings.savedFullscreen(context)).isFalse();
    }
}
