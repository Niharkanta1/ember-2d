package dev.ember2d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.build.TileLayers;
import org.junit.jupiter.api.Test;

/**
 * Branch copy cost (F-072 performance, I-1401): copying a 128 x 128 level with three tile layers and 200 objects,
 * which the evaluator does only for a state with more than one remaining user. The target is under 1 ms on desktop;
 * the assertion is looser so a busy build machine does not fail it, the measured figure is printed.
 */
class BranchCopyTimingTest {

    @Test
    void aBranchCopyOfALargeLevelTakesUnderAMillisecond() {
        LevelState from = new LevelState(128, 128);
        LevelState to = new LevelState(128, 128);
        for (String name : new String[] {"floor", "walls", "decor"}) {
            TileLayers.Layer layer = from.layers.layer(name);
            for (int y = 0; y < 128; y++) {
                for (int x = 0; x < 128; x++) {
                    layer.set(x, y, 1 + (x * 7 + y) % 40);
                    from.grid.set(x, y, (x + y) % 3);
                }
            }
        }
        for (int i = 0; i < 200; i++) {
            from.objects.add("enemy/slime", i % 128 + 0.5f, i / 2 + 0.5f).genId = "place/" + i;
        }
        for (int i = 0; i < 500; i++) {   // warm up
            to.copyFrom(from);
        }
        long best = Long.MAX_VALUE;
        long total = 0;
        int runs = 2000;
        for (int i = 0; i < runs; i++) {
            long start = System.nanoTime();
            to.copyFrom(from);
            long took = System.nanoTime() - start;
            best = Math.min(best, took);
            total += took;
        }
        System.out.printf(java.util.Locale.ROOT, "branch copy 128 x 128, 3 layers, 200 objects: mean %.3f ms, best %.3f ms%n",
                total / 1e6 / runs, best / 1e6);
        assertThat(to.objects.size()).isEqualTo(200);
        assertThat(to.layers.layer("decor").get(5, 5)).isEqualTo(from.layers.layer("decor").get(5, 5));
        assertThat(total / 1e6 / runs).as("mean milliseconds a copy").isLessThan(5.0);
    }
}
