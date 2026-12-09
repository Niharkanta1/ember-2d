package dev.ember2d.demo.levelsaves;

import dev.ember2d.app.EngineConfig;

/** The level saves demo (F-073): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoLevelSavesGame {

    /** Scripted runs (emulator, logcat): play and save, or continue the save. */
    public enum Script { NONE, SAVE, RESTORE }

    /** The save slot the demo uses. */
    static final int SLOT = 0;

    /** Demo options, kept across scenes: the changed room set, and whether saves keep a snapshot. */
    static boolean changedRooms;
    static boolean keepSnapshot = true;
    static long seed = Levels.FIRST_SEED;
    /** Export TMX (desktop dev runs only), or null. */
    static LevelFiles files;

    private DemoLevelSavesGame() {
    }

    /** Enables Export TMX (the desktop dev launcher). */
    public static void setLevelFiles(LevelFiles levelFiles) {
        files = levelFiles;
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        // desktop runs: -Ddemo.levelsaves.script=save|restore and -Ddemo.levelsaves.changed=true
        String script = System.getProperty("demo.levelsaves.script", "none");
        return config(devMode, version, Script.valueOf(script.toUpperCase(java.util.Locale.ROOT)),
                Boolean.getBoolean("demo.levelsaves.changed"), null);
    }

    /**
     * The game's engine configuration. A {@code script} run plays the first level by script and saves it, or
     * continues the save, and logs the outcome and checksum (the Android launcher takes it from intent extras);
     * {@code changedRooms} starts with the changed room set; {@code levelFiles} enables Export TMX.
     */
    public static EngineConfig config(boolean devMode, String version, Script script, boolean changedRooms,
            LevelFiles levelFiles) {
        DemoLevelSavesGame.changedRooms = changedRooms;
        files = levelFiles;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = () -> script == Script.NONE ? new TitleScene("") : new PlayScene(script);
        config.inputBindings = "input";
        config.saveFolder = "demo-level-saves";
        config.components = new DemoLevelSavesComponents();
        config.devMode = devMode;
        return config;
    }
}
