package dev.ember2d.editor.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/**
 * The editor's music fade is the runtime's (F-011 {@code GdxAudio.update}: the incoming track rises by
 * {@code delta / fade}, the outgoing one falls by the same rate, 0 s switches at once). Change both together.
 */
class MusicFadeMathTest {

    @Test
    void linearInAndOutOverTheFadeTime() {
        assertThat(MusicFadeMath.fadeIn(0f, 2f)).isZero();
        assertThat(MusicFadeMath.fadeIn(0.5f, 2f)).isCloseTo(0.25f, within(1e-6f));
        assertThat(MusicFadeMath.fadeIn(3f, 2f)).isEqualTo(1f);
        assertThat(MusicFadeMath.fadeIn(0f, 0f)).as("0 s switches at once").isEqualTo(1f);
        assertThat(MusicFadeMath.fadeOut(1f, 0.5f, 2f)).isCloseTo(0.75f, within(1e-6f));
        assertThat(MusicFadeMath.fadeOut(0.5f, 0.5f, 2f)).as("from a half-faded level").isCloseTo(0.25f,
                within(1e-6f));
        assertThat(MusicFadeMath.fadeOut(1f, 5f, 2f)).isZero();
        assertThat(MusicFadeMath.fadeOut(1f, 0f, 0f)).isZero();
    }
}
