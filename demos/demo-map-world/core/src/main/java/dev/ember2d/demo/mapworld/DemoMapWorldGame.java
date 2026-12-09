package dev.ember2d.demo.mapworld;

import dev.ember2d.app.EngineConfig;

/** The map world demo (F-079): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoMapWorldGame {

    /** The save slot the demo uses. */
    static final int SLOT = 0;

    private DemoMapWorldGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; desktop runs walk the scripted route with {@code -Ddemo.mapworld.walk=true}. */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, Boolean.getBoolean("demo.mapworld.walk"));
    }

    /**
     * The game's engine configuration. A {@code walk} run starts a new game and walks the hero through every room by
     * script, logging each room entry (the Android launcher takes it from the {@code walk} intent extra).
     */
    public static EngineConfig config(boolean devMode, String version, boolean walk) {
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.06f, 0.05f, 0.09f, 1f);
        config.firstScene = () -> new WorldScene(walk);
        config.inputBindings = "input";
        config.saveFolder = "demo-map-world";
        config.components = new DemoMapWorldComponents();
        config.devMode = devMode;
        return config;
    }
}
