package dev.ember2d.demo.procgen;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;

/**
 * The demo's generator (F-040), shared by the scene and the seed-sweep tests: the built-in steps plus the
 * platformer's jump check ({@code jump}: 3 cells up, 5 across, through {@code rock}).
 */
final class Levels {

    static final String[] PIPELINES = {"levelgen/dungeon", "levelgen/cave", "levelgen/rooms", "levelgen/town"};
    static final String[] NAMES = {"Dungeon", "Cave", "Rooms", "Town"};

    private Levels() {
    }

    static LevelGenerator generator(Assets assets) {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        steps.reach("jump", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]));
        return new LevelGenerator(assets, steps);
    }
}
