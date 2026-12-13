package dev.ember2d.demo.overworld;

import dev.ember2d.app.EngineConfig;

/**
 * The overworld demo (F-078): the engine configuration, shared by the desktop and Android launchers.
 * {@code -Ddemo.overworld.script=true} measures the frame time close up and of the whole map once the first world
 * shows, saves, continues and quits (scripted runs read the timings, sizes and checksums from the log).
 */
public final class DemoOverworldGame {

    private static String version = "dev";

    private DemoOverworldGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, Boolean.getBoolean("demo.overworld.script"));
    }

    /** The game's engine configuration; with {@code script} the scripted run (the Android launcher: intent extra). */
    public static EngineConfig config(boolean devMode, String version, boolean script) {
        DemoOverworldGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = () -> new OverworldScene(Levels.FIRST_SEED, false, script);
        config.inputBindings = "input";
        config.saveFolder = "demo-overworld";
        config.components = new DemoOverworldComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
