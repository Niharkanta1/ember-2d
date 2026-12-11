package dev.ember2d.demo.minimap;

import dev.ember2d.app.EngineConfig;
import dev.ember2d.app.EngineContext;
import dev.ember2d.save.LoadResult;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SlotMeta;

/**
 * The minimap demo (F-081): the engine configuration, shared by the desktop and Android launchers. The castle world of
 * demo-map-world with a corner minimap and a full map (room cells), and a generated cave (tiles); both explorations
 * are saved in one slot.
 */
public final class DemoMinimapGame {

    /** The save slot the demo uses. */
    static final int SLOT = 0;
    /** The cave's seed: the same cave every run, so its saved exploration fits. */
    static final long CAVE_SEED = 20261211L;

    private DemoMinimapGame() {
    }

    /** The game's engine configuration, with the version "dev". */
    public static EngineConfig config(boolean devMode) {
        return config(devMode, "dev");
    }

    /**
     * The game's engine configuration; desktop runs walk the scripted routes (castle, then cave) with
     * {@code -Ddemo.minimap.walk=true}.
     */
    public static EngineConfig config(boolean devMode, String version) {
        return config(devMode, version, Boolean.getBoolean("demo.minimap.walk"));
    }

    /**
     * The game's engine configuration. A {@code walk} run starts a new game, walks the hero through every castle room
     * and then across the cave by script, logging what the maps show and their draw times (the Android launcher takes
     * it from the {@code walk} intent extra).
     */
    public static EngineConfig config(boolean devMode, String version, boolean walk) {
        EngineConfig config = new EngineConfig();
        config.virtualWidth = 320;
        config.virtualHeight = 180;
        config.backgroundColor.set(0.06f, 0.05f, 0.09f, 1f);
        config.firstScene = () -> new CastleScene(walk);
        config.inputBindings = "input";
        config.saveFolder = "demo-minimap";
        config.components = new DemoMinimapComponents();
        config.devMode = devMode;
        return config;
    }

    /** The slot's data (both scenes write into it), or empty data. */
    static SaveData slotData(EngineContext context) {
        LoadResult saved = context.saves().load(SLOT);
        return saved.ok() ? saved.data() : new SaveData();
    }

    static void save(EngineContext context, SaveData data, String scene, String summary) {
        context.saves().save(SLOT, new SlotMeta(scene, 0f, summary), data);
    }
}
