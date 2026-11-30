package dev.ember2d.demo.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.check.Reachability;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The demo's four pipelines over 1,000 consecutive seeds each, headless (F-040 acceptance 1, I-1260): every seed
 * gives a level; the exit and every placed object are reachable from the start (walking for the top-down levels,
 * the platformer's jump for the side-on ones) and nothing stands in rock or wall.
 */
class SeedSweepTest {

    static final int SEEDS = 1000;

    final LevelGenerator generator = Levels.generator(HeadlessAssets.create());

    void sweep(String pipeline, Reachability reach, String solid) {
        List<String> failures = new ArrayList<>();
        long worst = 0;
        long total = 0;
        int attempts = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            long start = System.nanoTime();
            GeneratedLevel level;
            try {
                level = generator.generate(pipeline, seed, null);
            } catch (LevelGenerationException e) {
                failures.add(seed + ": " + e.reason());
                continue;
            }
            long took = System.nanoTime() - start;
            worst = Math.max(worst, took);
            total += took;
            attempts += level.attempts();
            IntGrid g = level.grid();
            GridPoint2 s = g.mark("start");
            GridPoint2 x = g.mark("exit");
            int[] d = new int[g.width() * g.height()];
            reach.distances(g, level.kinds(), s.x, s.y, d);
            if (d[x.y * g.width() + x.x] < 0) {
                failures.add(seed + ": exit unreachable");
            }
            int wall = level.kinds().id(solid);
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                int ox = (int) Math.floor(o.x);
                int oy = (int) Math.floor(o.y);
                if (g.get(ox, oy) == wall) {
                    failures.add(seed + ": " + o.type + " in " + solid);
                } else if (d[oy * g.width() + ox] < 0) {
                    failures.add(seed + ": " + o.type + " unreachable at " + ox + "," + oy);
                }
            }
        }
        System.out.printf(java.util.Locale.ROOT, "%s: %d seeds, mean %.2f ms, worst %.1f ms, attempts %.2f a level%n",
                pipeline, SEEDS, total / 1e6 / SEEDS, worst / 1e6, attempts / (double) SEEDS);
        assertThat(failures).as(pipeline).isEmpty();
    }

    @Test
    void dungeon() {
        sweep("levelgen/dungeon", new WalkReachability("wall"), "wall");
    }

    @Test
    void cave() {
        sweep("levelgen/cave", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]), "rock");
    }

    @Test
    void rooms() {
        sweep("levelgen/rooms", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]), "rock");
    }

    @Test
    void town() {
        sweep("levelgen/town", new WalkReachability("wall"), "wall");
    }

    @Test
    void theSameSeedGivesTheSameChecksums() {
        long[] expected = new long[Levels.PIPELINES.length];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = generator.generate(Levels.PIPELINES[i], 0x7F3A21C9L, null).checksum();
        }
        LevelGenerator fresh = Levels.generator(HeadlessAssets.create());
        for (int i = 0; i < expected.length; i++) {
            assertThat(fresh.generate(Levels.PIPELINES[i], 0x7F3A21C9L, null).checksum()).isEqualTo(expected[i]);
        }
    }
}
