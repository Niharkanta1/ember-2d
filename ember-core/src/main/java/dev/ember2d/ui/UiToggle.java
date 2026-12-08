package dev.ember2d.ui;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import dev.ember2d.core.PublicApi;

/**
 * An on/off setting a layout's {@code CheckBox} can drive with {@code "action": "<name>"} (F-062), registered with
 * {@link UiLayouts#addToggle}. A toggle that is not {@link #supported()} hides its check box (for example fullscreen on
 * Android).
 */
@PublicApi
public interface UiToggle {

    /** Whether the setting exists on this platform. */
    boolean supported();

    /** The current state. */
    boolean get();

    /** Changes the state. */
    void set(boolean on);

    /**
     * Fullscreen on desktop, not saved: switches between the monitor's current mode and the window size it had before.
     * Unsupported on other platforms and without a graphics backend. {@code DisplaySettings} in {@code ember.app}
     * wraps it to keep the choice in the settings store.
     */
    static UiToggle fullscreen() {
        return new UiToggle() {
            private int windowWidth = 1280;
            private int windowHeight = 720;

            @Override
            public boolean supported() {
                return Gdx.app != null && Gdx.graphics != null
                        && Gdx.app.getType() == Application.ApplicationType.Desktop;
            }

            @Override
            public boolean get() {
                return supported() && Gdx.graphics.isFullscreen();
            }

            @Override
            public void set(boolean on) {
                if (!supported() || on == Gdx.graphics.isFullscreen()) {
                    return;
                }
                if (on) {
                    windowWidth = Math.max(320, Gdx.graphics.getWidth());
                    windowHeight = Math.max(180, Gdx.graphics.getHeight());
                    Gdx.graphics.setFullscreenMode(Gdx.graphics.getDisplayMode());
                } else {
                    Gdx.graphics.setWindowedMode(windowWidth, windowHeight);
                }
            }
        };
    }
}
