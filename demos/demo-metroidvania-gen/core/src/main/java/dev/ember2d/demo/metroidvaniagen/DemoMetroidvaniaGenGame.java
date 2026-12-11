package dev.ember2d.demo.metroidvaniagen;

import dev.ember2d.app.EngineConfig;

/**
 * The generated Metroidvania demo (F-080): the engine configuration, shared by the desktop and Android launchers. Each
 * seed gives a side-on world of 10 to 14 rooms whose locks (a raised ledge for the double jump, a red key door, a
 * pit for the dash) open in order; the progression check proves every world finishable before it is played.
 */
public final class DemoMetroidvaniaGenGame {

    /** The save slot the demo uses. */
    static final int SLOT = 0;

    private DemoMetroidvaniaGenGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; desktop runs do the scripted run with {@code -Ddemo.metroidvaniagen.walk=true}. */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, Boolean.getBoolean("demo.metroidvaniagen.walk"));
    }

    /**
     * The game's engine configuration. A {@code walk} run sweeps 1,000 seeds (finishable worlds, lock order, the
     * combined checksum and times, logged), then plays the first world by script: it goes to each pickup in the order
     * the check found, takes it, and ends at the goal (the Android launcher takes it from the {@code walk} extra).
     */
    public static EngineConfig config(boolean devMode, String version, boolean walk) {
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.06f, 0.05f, 0.09f, 1f);
        config.firstScene = () -> new GenScene(walk, null);
        config.inputBindings = "input";
        config.saveFolder = "demo-metroidvania-gen";
        config.components = new DemoMetroidvaniaGenComponents();
        config.devMode = devMode;
        return config;
    }
}
