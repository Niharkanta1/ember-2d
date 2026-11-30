package dev.ember2d.demo.stress;

import dev.ember2d.app.EngineConfig;

/** Stress Lab (F-037): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoStressLabGame {

    private static String version = "dev";

    private DemoStressLabGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoStressLabGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 640;   // room for thousands of objects on one screen
        config.virtualHeight = 360;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = MenuScene::new;
        String start = System.getProperty("stress.scene");   // measuring runs: straight into a scene
        if (start != null) {
            config.firstScene = () -> Scenes.create(start.trim());
        }
        config.inputBindings = "input";
        config.saveFolder = "demo-stress-lab";
        config.components = new DemoStressLabComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
