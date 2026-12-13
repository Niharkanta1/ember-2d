package dev.ember2d.demo.roomterrain;

import dev.ember2d.app.EngineConfig;

/**
 * The seamless rooms demo (F-077): the engine configuration, shared by the desktop and Android launchers.
 * {@code -Ddemo.roomterrain.time=true} times both pipelines once the first level shows, logs the result and quits
 * (scripted runs read the checksum and the timing from the log).
 */
public final class DemoRoomTerrainGame {

    private static String version = "dev";

    private DemoRoomTerrainGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, 0, Boolean.getBoolean("demo.roomterrain.time"));
    }

    /**
     * The game's engine configuration, starting on level {@code first} ({@link Levels#NAMES}); with
     * {@code timeAndExit} the first level times both pipelines, logs the result and quits (the Android launcher takes
     * both from intent extras).
     */
    public static EngineConfig config(boolean devMode, String version, int first, boolean timeAndExit) {
        DemoRoomTerrainGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        int index = Math.floorMod(first, Levels.NAMES.length);
        config.firstScene = () -> new RoomScene(index, Levels.FIRST_SEED, timeAndExit);
        config.inputBindings = "input";
        config.saveFolder = "demo-room-terrain";
        config.components = new DemoRoomTerrainComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
