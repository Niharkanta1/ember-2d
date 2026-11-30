package dev.ember2d.demo.ai;

import dev.ember2d.app.EngineConfig;

/** The AI demo (F-038): the engine configuration, shared by the desktop and Android launchers. */
public final class DemoAiGame {

    private static String version = "dev";

    private DemoAiGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The game's engine configuration; {@code version} comes from the launcher. */
    public static EngineConfig config(boolean devMode, String version) {
        DemoAiGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;   // the whole squad room (30 x 18 tiles) nearly fits
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        String start = System.getProperty("demo.ai.start", "");   // desktop runs: -Ddemo.ai.start=squad, village or crowd
        config.firstScene = start.equals("squad") ? SquadScene::new
                : start.equals("village") ? () -> new VillageScene("town")
                : start.equals("crowd") ? CrowdScene::new : MenuScene::new;
        config.climate = "climate";   // the village's clock and weather (F-039): climate/calendar, sky, weather
        config.inputBindings = "input";
        config.saveFolder = "demo-ai";
        config.components = new DemoAiComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
