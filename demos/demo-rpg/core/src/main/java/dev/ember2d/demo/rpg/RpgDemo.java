package dev.ember2d.demo.rpg;

import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.rpg.bench.LightingBenchScene;
import dev.ember2d.demo.rpg.spike.SpikeBench;
import dev.ember2d.render.RenderMode;

/**
 * RPG demo setup (I-450), shared by the desktop and Android launchers: a small town and a cellar with an Ink
 * conversation, a locked door, a chest that stays open, and a cutscene staged with kit-novel, built on kit-common,
 * kit-topdown and kit-novel through their public API only.
 */
public final class RpgDemo {

    private static String version = "dev";

    private RpgDemo() {
    }

    /** The demo's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /** The demo's engine configuration; {@code version} is shown in the main menu. */
    public static EngineConfig config(boolean devMode, String version) {
        RpgDemo.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.06f, 0.05f, 0.07f, 1f);
        config.firstScene = MenuScene::new;
        config.inputBindings = "input";
        config.saveFolder = "demo-rpg";
        config.components = new RpgComponents();
        config.devMode = devMode;
        if (devMode && LightingBenchScene.requested()) {   // the lighting bench (F-031): -Dbench.lighting=1
            boolean hd = LightingBenchScene.hd();
            config.firstScene = LightingBenchScene::new;
            config.virtualWidth = hd ? 1920 : 320;
            config.virtualHeight = hd ? 1080 : 180;
            config.renderMode = hd ? RenderMode.SMOOTH : RenderMode.PIXEL_PERFECT;
        }
        if (devMode && SpikeBench.requested()) {   // the S-05 spike's prototype bench, kept for reference: -Dspike.bench=1
            boolean hd = SpikeBench.hd();
            config.firstScene = dev.ember2d.demo.rpg.spike.BenchScene::new;
            config.virtualWidth = hd ? 1920 : 320;
            config.virtualHeight = hd ? 1080 : 180;
            config.renderMode = hd ? RenderMode.SMOOTH : RenderMode.PIXEL_PERFECT;
        }
        return config;
    }

    static String version() {
        return version;
    }
}
