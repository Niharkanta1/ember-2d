package dev.ember2d.demo.audio;

import dev.ember2d.app.EngineConfig;

/** Audio: the engine configuration, shared by the desktop and Android launchers. */
public final class DemoAudioGame {

    private static String version = "dev";

    private DemoAudioGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoAudioGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        config.firstScene = () -> new MainScene(MainScene.SCENE);
        config.sceneForFile = MainScene::new;   // the editor's Play This Scene starts at any scene file (F-070)
        config.inputBindings = "input";
        config.saveFolder = "demo-audio";
        config.components = new DemoAudioComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
