package dev.ember2d.demo.procgen;

import dev.ember2d.app.EngineConfig;

/** The procedural levels demo (F-040): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoProcgenGame {

    private static String version = "dev";

    private DemoProcgenGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoProcgenGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        int first = Integer.getInteger("demo.procgen.level", 0);   // desktop runs: -Ddemo.procgen.level=0..3
        config.firstScene = () -> new ProcgenScene(Math.floorMod(first, Levels.PIPELINES.length), 0x7F3A21C9L);
        config.inputBindings = "input";
        config.saveFolder = "demo-procgen";
        config.components = new DemoProcgenComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
