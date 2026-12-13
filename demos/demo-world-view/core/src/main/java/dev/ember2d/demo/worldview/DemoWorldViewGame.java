package dev.ember2d.demo.worldview;

import dev.ember2d.app.EngineConfig;

/**
 * The World view demo (F-082): the engine configuration, shared by the desktop and Android launchers.
 * {@code -Ddemo.worldview.exit=true} quits once the world shows (scripted runs read the check from the log).
 */
public final class DemoWorldViewGame {

    private static String version = "dev";

    private DemoWorldViewGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoWorldViewGame.version = version == null || version.isBlank() ? "dev" : version;
        boolean exitOnShow = Boolean.getBoolean("demo.worldview.exit");
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = () -> new WorldViewScene(exitOnShow);
        config.inputBindings = "input";
        config.saveFolder = "demo-world-view";
        config.components = new DemoWorldViewComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
