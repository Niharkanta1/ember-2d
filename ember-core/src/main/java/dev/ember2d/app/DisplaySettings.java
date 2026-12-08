package dev.ember2d.app;

import dev.ember2d.core.PublicApi;
import dev.ember2d.save.SaveData;
import dev.ember2d.ui.UiLayouts;
import dev.ember2d.ui.UiToggle;
import java.util.Objects;

/**
 * Desktop display settings kept in the settings store (F-062): fullscreen on or off. Call {@link #apply} once at start
 * (for example in the first scene's {@code enter}) to restore the saved choice, and {@link #attach} to let a layout's
 * {@code "action": "fullscreen"} check box change and save it. On Android and without a graphics backend nothing
 * happens and {@link #supported()} is false.
 */
@PublicApi
public final class DisplaySettings {

    /** The settings key. */
    public static final String FULLSCREEN = "display.fullscreen";

    private static final UiToggle FULLSCREEN_TOGGLE = UiToggle.fullscreen();

    private DisplaySettings() {
    }

    /** Whether the platform can switch to fullscreen (desktop). */
    public static boolean supported() {
        return FULLSCREEN_TOGGLE.supported();
    }

    /** Whether the window is fullscreen now. */
    public static boolean fullscreen() {
        return FULLSCREEN_TOGGLE.get();
    }

    /** Switches fullscreen on or off and saves the choice. */
    public static void setFullscreen(EngineContext context, boolean on) {
        settings(context).set(FULLSCREEN, on);
        FULLSCREEN_TOGGLE.set(on);
    }

    /** The saved choice (false when never set). */
    public static boolean savedFullscreen(EngineContext context) {
        return settings(context).getBool(FULLSCREEN, false);
    }

    /** Applies the saved choice. */
    public static void apply(EngineContext context) {
        if (supported()) {
            FULLSCREEN_TOGGLE.set(savedFullscreen(context));
        }
    }

    /** A toggle that switches fullscreen and saves the choice. */
    public static UiToggle fullscreenToggle(EngineContext context) {
        Objects.requireNonNull(context, "context");
        return new UiToggle() {
            @Override
            public boolean supported() {
                return DisplaySettings.supported();
            }

            @Override
            public boolean get() {
                return DisplaySettings.fullscreen();
            }

            @Override
            public void set(boolean on) {
                setFullscreen(context, on);
            }
        };
    }

    /** Makes {@code "action": "fullscreen"} in the layouts' check boxes save the choice. */
    public static void attach(EngineContext context, UiLayouts layouts) {
        layouts.addToggle("fullscreen", fullscreenToggle(context));
    }

    private static SaveData settings(EngineContext context) {
        return Objects.requireNonNull(context, "context").saves().settings();
    }
}
