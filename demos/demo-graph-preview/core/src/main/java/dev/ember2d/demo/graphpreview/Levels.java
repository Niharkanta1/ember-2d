package dev.ember2d.demo.graphpreview;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;

/**
 * The demo's generator (F-075), shared by the scene and the tests: the built-in steps plus the game's own
 * ({@link DemoSteps}), the same registry the editor's Level Graph preview builds.
 */
final class Levels {

    /** The two level graphs the demo shows. */
    static final String[] GRAPHS = {"levelgen/lantern_dungeon", "levelgen/platformer"};
    static final String[] NAMES = {"Lantern dungeon", "Platformer"};

    private Levels() {
    }

    static StepRegistry steps() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        new DemoSteps().register(steps);
        return steps;
    }

    static LevelGenerator generator(Assets assets) {
        return new LevelGenerator(assets, steps());
    }

    /** The index of a graph ID in {@link #GRAPHS}, or -1. */
    static int index(String id) {
        for (int i = 0; i < GRAPHS.length; i++) {
            if (GRAPHS[i].equals(id)) {
                return i;
            }
        }
        return -1;
    }
}
