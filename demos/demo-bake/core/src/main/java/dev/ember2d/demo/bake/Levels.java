package dev.ember2d.demo.bake;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;

/**
 * The demo's levels (F-076), shared by the scene and the tests. All three come from files the editor wrote: a pinned
 * level ({@code levels/keep.level.json}, made with Pin Level and edited in its Map tab), the same graph and seed
 * without the pinned changes, and a level stitched from rooms baked with Bake to Room ({@code rooms/hall_room_*.tmx}
 * in the room set {@code rooms/baked}).
 */
final class Levels {

    static final String PINNED = "levels/keep";
    static final String GRAPH = "levelgen/dungeon_graph";
    static final String BAKED_HALLS = "levelgen/baked_halls";
    static final String[] NAMES = {"Pinned level", "Without the pins", "Baked rooms"};

    private Levels() {
    }

    static StepRegistry steps() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        return steps;
    }

    static LevelGenerator generator(Assets assets) {
        return new LevelGenerator(assets, steps());
    }
}
