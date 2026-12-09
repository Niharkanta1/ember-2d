package dev.ember2d.editor.audio;

/**
 * The runtime's music fade (F-011, as {@code GdxAudio} does it; F-064 decision 3B): linear. A track fading in rises
 * from 0 by {@code delta / seconds} a frame to 1; the track it replaces falls from its level by the same rate to 0 and
 * stops. A fade of 0 seconds switches at once. Each track plays at master × music × its level. If F-011's fade ever
 * changes, change it here too ({@code MusicFadeMathTest} names both).
 */
final class MusicFadeMath {

    private MusicFadeMath() {
    }

    /** The level of a track fading in, {@code t} seconds after it started. */
    static float fadeIn(float t, float seconds) {
        return seconds <= 0f ? 1f : Math.min(1f, Math.max(0f, t / seconds));
    }

    /** The level of a track fading out from {@code start}, {@code t} seconds after the fade began. */
    static float fadeOut(float start, float t, float seconds) {
        return seconds <= 0f ? 0f : Math.max(0f, start - Math.max(0f, t) / seconds);
    }
}
