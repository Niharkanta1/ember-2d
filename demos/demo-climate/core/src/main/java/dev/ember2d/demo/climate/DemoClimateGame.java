package dev.ember2d.demo.climate;

import dev.ember2d.app.EngineConfig;

/** Climate: the engine configuration, shared by the desktop and Android launchers. */
public final class DemoClimateGame {

    private static String version = "dev";

    private DemoClimateGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoClimateGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.47f, 0.71f, 0.93f, 1f);   // the sky; the lightmap darkens it at night
        config.firstScene = MeadowScene::new;
        config.climate = "climate";   // climate/calendar.json, sky.json, weather.json (F-039)
        config.inputBindings = "input";
        config.saveFolder = "demo-climate";
        config.components = new DemoClimateComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
