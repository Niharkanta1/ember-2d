package dev.ember2d.demo.uilayout;

import dev.ember2d.app.EngineConfig;
import dev.ember2d.ui.UiMode;

/**
 * UI Layout: the engine configuration, shared by the desktop and Android launchers. The UI is in screen pixels
 * ({@link UiMode#SCREEN}) scaled by the screen height / 180 (F-062): 4x at 720p, 6x at 1080p and 12x at 4K, so the
 * layouts keep their proportions in a window, at 1080p and in fullscreen, and the pixel font stays sharp.
 */
public final class DemoUiLayoutGame {

    private static String version = "dev";

    private DemoUiLayoutGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoUiLayoutGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.uiMode = UiMode.SCREEN;
        config.uiReferenceHeight = 180f;
        config.firstScene = MainScene::new;
        config.inputBindings = "input";
        config.saveFolder = "demo-ui-layout";
        config.components = new DemoUiLayoutComponents();
        config.devMode = devMode;
        return config;
    }

    /**
     * Starts at another screen ({@code "title"}, {@code "options"} or {@code "play"}), for screenshot runs of each
     * layout; the desktop launcher's {@code --start=} in a dev run.
     */
    public static void startAt(EngineConfig config, String screen) {
        config.firstScene = switch (screen) {
            case "title" -> MainScene::new;
            case "options" -> OptionsScene::new;
            case "play" -> PlayScene::new;
            default -> throw new IllegalArgumentException("--start: title, options or play (was \"" + screen + "\")");
        };
    }

    static String version() {
        return version;
    }
}
