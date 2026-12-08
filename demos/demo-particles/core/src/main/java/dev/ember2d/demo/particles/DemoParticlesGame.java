package dev.ember2d.demo.particles;

import dev.ember2d.app.EngineConfig;

/** Particles: the engine configuration, shared by the desktop and Android launchers. */
public final class DemoParticlesGame {

    private static String version = "dev";

    private DemoParticlesGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoParticlesGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = MainScene::new;
        config.inputBindings = "input";
        config.saveFolder = "demo-particles";
        config.components = new DemoParticlesComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
