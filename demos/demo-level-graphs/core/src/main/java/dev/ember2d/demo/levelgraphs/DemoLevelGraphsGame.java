package dev.ember2d.demo.levelgraphs;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.app.EngineConfig;

/** The level graphs demo (F-072): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoLevelGraphsGame {

    private static String version = "dev";

    private DemoLevelGraphsGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        // desktop runs: -Ddemo.levelgraphs.level=0..2 and -Ddemo.levelgraphs.time=true
        return config(devMode, version, Integer.getInteger("demo.levelgraphs.level", 0),
                Boolean.getBoolean("demo.levelgraphs.time"));
    }

    /**
     * The game's engine configuration, starting on graph {@code firstGraph} (0 to 2); with {@code timeAtStart} the
     * first level runs the Time measurement (20 seeds of every graph) once it shows, for scripted runs that read the
     * log (the Android launcher takes both from intent extras).
     */
    public static EngineConfig config(boolean devMode, String version, int firstGraph, boolean timeAtStart) {
        DemoLevelGraphsGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        int first = Math.floorMod(firstGraph, Levels.GRAPHS.length);
        config.firstScene = () -> new GraphScene(first, 0x7F3A21C9L, new ObjectMap<>(), timeAtStart);
        config.inputBindings = "input";
        config.saveFolder = "demo-level-graphs";
        config.components = new DemoLevelGraphsComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
