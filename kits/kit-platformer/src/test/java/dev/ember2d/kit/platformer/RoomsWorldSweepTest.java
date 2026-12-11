package dev.ember2d.kit.platformer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.world.AbilityProfiles;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.kit.procgen.world.ProgressionCheck;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.kit.procgen.world.RoomsWorld;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Generated side-on worlds checked with the default body's jump profiles (F-080 criterion 3, in the kit). */
class RoomsWorldSweepTest {

    static RoomsWorld.Params params() {
        RoomsWorld.Params p = new RoomsWorld.Params();
        p.length = 9;
        p.branches = 4;
        p.loops = 1;
        p.locks = List.of("ability:double_jump", "key:red", "ability:dash");
        return p;
    }

    @Test
    void everySeedGivesAFinishableWorldWithEachLockAfterItsItem() {
        AbilityProfiles profiles = JumpReachability.profiles(new PlatformerBody(), 1f, "wall");
        RoomsWorld.Params p = params();
        List<String> failed = new ArrayList<>();
        int attempts = 0;
        long t0 = System.nanoTime();
        int n = 200;
        for (long seed = 1; seed <= n; seed++) {
            try {
                GeneratedWorld w = RoomsWorld.generate(p, seed, profiles);
                attempts += w.attempts();
                assertThat(w.progression().clean()).isTrue();
                assertThat(w.rooms().size()).isBetween(p.length, p.length + p.branches);
            } catch (RuntimeException e) {
                failed.add(seed + ": " + e.getMessage());
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("sweep " + n + " seeds: " + ms + " ms, " + attempts + " attempts");
        assertThat(failed).isEmpty();
    }

    @Test
    void theRaisedDoorwayNeedsTheDoubleJumpEvenWithoutItsGate() {
        AbilityProfiles profiles = JumpReachability.profiles(new PlatformerBody(), 1f, "wall");
        RoomsWorld.Params p = params();
        p.locks = List.of("ability:double_jump");
        for (long seed = 1; seed <= 50; seed++) {
            GeneratedWorld w = RoomsWorld.generate(p, seed, profiles);
            // the same rooms without the gate and without the double jump pickup: the walls alone must stop the hero
            RoomGrids bare = new RoomGrids() {
                @Override
                public IntGrid grid(WorldRoom room) {
                    return w.grid(room);
                }

                @Override
                public CellKinds kinds(WorldRoom room) {
                    return w.kinds(room);
                }

                @Override
                public List<RoomObject> objects(WorldRoom room) {
                    return w.objects(room).stream().filter(o -> o.property("requires") == null
                            && o.property("grants") == null).toList();
                }
            };
            ProgressionCheck.Result r = ProgressionCheck.run(w.world(), bare, profiles, w.startRoom(),
                    p.screenWidth / 2f, 3.5f, w.goalRoom());
            assertThat(r.finishable()).as("seed " + seed + ": the goal is behind the ledge").isFalse();
        }
    }
}
