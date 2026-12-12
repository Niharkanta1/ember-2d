package dev.ember2d.demo.graphpreview;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.kit.procgen.DevLevel;
import java.util.Map;

/**
 * The graph preview demo (F-075): the engine configuration, shared by the desktop and Android launchers. A dev run
 * started by the editor's "Play this seed" opens the editor's graph, seed and values ({@link DevLevel}).
 */
public final class DemoGraphPreviewGame {

    /** The seed the demo starts with. */
    public static final long FIRST_SEED = 0x7F3A21C9L;
    private static String version = "dev";

    private DemoGraphPreviewGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /**
     * The game's engine configuration; {@code version} comes from the launcher. In dev mode the editor's level
     * ({@link DevLevel#requested()}) chooses the first graph, seed and values; {@code -Ddemo.graphpreview.exit=true}
     * quits once the first level shows (scripted runs read the checksum from the log).
     */
    public static EngineConfig config(boolean devMode, String version) {
        int first = 0;
        long seed = FIRST_SEED;
        ObjectMap<String, String> values = new ObjectMap<>();
        DevLevel dev = devMode ? requested() : null;
        if (dev != null && Levels.index(dev.id()) >= 0) {
            first = Levels.index(dev.id());
            seed = dev.seed();
            for (Map.Entry<String, String> e : dev.values().entrySet()) {
                values.put(dev.id() + "/" + e.getKey(), e.getValue());
            }
        }
        return config(devMode, version, first, seed, values, Boolean.getBoolean("demo.graphpreview.exit"));
    }

    private static DevLevel requested() {
        try {
            return DevLevel.requested();
        } catch (IllegalArgumentException e) {
            GraphScene.LOG.warn("Ignoring the editor's level: " + e.getMessage());
            return null;
        }
    }

    /** The game's engine configuration, starting on graph {@code firstGraph} at {@code seed}. */
    public static EngineConfig config(boolean devMode, String version, int firstGraph, long seed,
            ObjectMap<String, String> values, boolean exitOnShow) {
        DemoGraphPreviewGame.version = version == null || version.isBlank() ? "dev" : version;
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 480;
        config.virtualHeight = 270;
        config.backgroundColor.set(0.08f, 0.07f, 0.12f, 1f);
        int first = Math.floorMod(firstGraph, Levels.GRAPHS.length);
        config.firstScene = () -> new GraphScene(first, seed, values, exitOnShow);
        config.inputBindings = "input";
        config.saveFolder = "demo-graph-preview";
        config.components = new DemoGraphPreviewComponents();
        config.devMode = devMode;
        return config;
    }

    static String version() {
        return version;
    }
}
