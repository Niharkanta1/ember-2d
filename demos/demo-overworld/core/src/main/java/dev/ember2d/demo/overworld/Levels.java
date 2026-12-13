package dev.ember2d.demo.overworld;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.check.WalkReachability;

/**
 * The demo's generator (F-078), shared by the scene and the tests: the built-in steps and the hero's reachability
 * {@code hike} (walks on everything but water, forest, rock and houses).
 */
final class Levels {

    /** The 256 x 256 overworld; its lake, forest and towns come from their own graphs. */
    static final String OVERWORLD = "levelgen/overworld";
    /** The same overworld at 128 x 128 (smaller zones), timed by scripted runs. */
    static final String OVERWORLD_128 = "levelgen/overworld128";
    /** The kinds the hero cannot walk on. */
    static final String[] SOLID = {"water", "forest", "rock", "house"};
    /** The seed the demo starts with. */
    static final long FIRST_SEED = 11L;

    private Levels() {
    }

    static LevelGenerator generator(Assets assets) {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        steps.reach("hike", new WalkReachability(SOLID));
        return new LevelGenerator(assets, steps);
    }
}
