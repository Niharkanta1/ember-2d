package dev.ember2d.demo.levelgraphs;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;

/**
 * The demo's generator (F-072), shared by the scene and the tests: the built-in steps, the graph nodes and the
 * platformer's jump check ({@code jump}: 3 cells up, 5 across, through {@code rock}).
 */
final class Levels {

    /** The three level graphs the demo shows. */
    static final String[] GRAPHS = {"levelgen/dungeon_graph", "levelgen/flooded_dungeon", "levelgen/platformer"};
    static final String[] NAMES = {"Dungeon (converted)", "Flooded dungeon", "Platformer"};
    /** demo-procgen's four pipelines, copied unchanged, for the conversion checks. */
    static final String[] PIPELINES = {"levelgen/dungeon", "levelgen/cave", "levelgen/rooms", "levelgen/town"};

    /** The pipelines whose conversions the overhead measurement compares (the town is wave function collapse only). */
    static final String[] OVERHEAD = {"levelgen/dungeon", "levelgen/cave", "levelgen/rooms"};

    private Levels() {
    }

    static LevelGenerator generator(Assets assets) {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        steps.reach("jump", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]));
        return new LevelGenerator(assets, steps);
    }
}
