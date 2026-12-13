package dev.ember2d.demo.bake;

import dev.ember2d.app.EngineConfig;

/**
 * The bake demo (F-076): the engine configuration, shared by the desktop and Android launchers.
 * {@code -Ddemo.bake.exit=true} quits once the first level shows (scripted runs read the checksum from the log).
 */
public final class DemoBakeGame {

    /** The seed of the baked-rooms level. */
    public static final long BAKED_SEED = 7L;
    private static String version = "dev";

    private DemoBakeGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, 0, Boolean.getBoolean("demo.bake.exit"));
    }

    /** The game's engine configuration, starting on level {@code first} ({@link Levels#NAMES}). */
    public static EngineConfig config(boolean devMode, String version, int first, boolean exitOnShow) {
        DemoBakeGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        int index = Math.floorMod(first, Levels.NAMES.length);
        config.firstScene = () -> new BakeScene(index, exitOnShow);
        config.inputBindings = "input";
        config.saveFolder = "demo-bake";
        config.components = new DemoBakeComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
