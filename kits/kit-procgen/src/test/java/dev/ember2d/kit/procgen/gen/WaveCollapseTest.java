package dev.ember2d.kit.procgen.gen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Wave function collapse, simple tiled model (F-040, I-1250). */
class WaveCollapseTest {

    /** Water (7) shades into sand (5) into grass (1), with a few trees (3) on grass: water never touches grass. */
    static final String[] ROWS = {
        "~~~~~~ssgggggg",
        "~~~~~ssgggTggg",
        "~~~~sssggggggg",
        "~~~ssgggggTggg",
        "~~~~ssgggggggg",
        "~~~~~ssggTgggg",
        "~~~~~~ssgggggg",
        "~~~~~sssgggggg"};

    static int gid(char c) {
        return c == '~' ? 7 : c == 's' ? 5 : c == 'T' ? 3 : 1;
    }

    static int[] sample() {
        int h = ROWS.length;
        int w = ROWS[0].length();
        int[] out = new int[w * h];
        for (int row = 0; row < h; row++) {
            for (int x = 0; x < w; x++) {
                out[(h - 1 - row) * w + x] = gid(ROWS[row].charAt(x));
            }
        }
        return out;
    }

    static Set<Long> pairs(int[] cells, int w, int h) {
        Set<Long> out = new HashSet<>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (x + 1 < w) {
                    out.add(0L << 40 | (long) cells[y * w + x] << 20 | cells[y * w + x + 1]);
                }
                if (y + 1 < h) {
                    out.add(1L << 40 | (long) cells[y * w + x] << 20 | cells[(y + 1) * w + x]);
                }
            }
        }
        return out;
    }

    @Test
    void everyNeighbourPairWasSeenInTheSample() {
        int[] sample = sample();
        WaveCollapse wfc = new WaveCollapse(sample, 14, 8);
        assertThat(wfc.tileCount()).isEqualTo(4);
        Set<Long> seen = pairs(sample, 14, 8);
        long worst = 0;
        for (long seed = 0; seed < 20; seed++) {
            int[] out = new int[64 * 64];
            long start = System.nanoTime();
            assertThat(wfc.generate(64, 64, new RandomXS(seed), 200, out)).as("seed " + seed).isTrue();
            worst = Math.max(worst, System.nanoTime() - start);
            assertThat(seen).containsAll(pairs(out, 64, 64));
            int[] again = new int[64 * 64];
            wfc.generate(64, 64, new RandomXS(seed), 200, again);
            assertThat(again).isEqualTo(out);
        }
        System.out.println("wave function collapse 64 x 64: worst " + worst / 1_000_000 + " ms");
    }

    @Test
    void thePipelineStepFillsKindsAndTiles() {
        ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
        StringBuilder rows = new StringBuilder();
        for (String r : ROWS) {
            rows.append(rows.length() == 0 ? "" : ", ").append('"').append(r).append('"');
        }
        assets.put("levelgen/coast", "{\"version\": 1, \"size\": [40, 30], \"kinds\": [\"empty\", \"floor\", \"wall\", "
                + "\"water\"], \"steps\": [{\"step\": \"wfc\", \"out\": \"ground\", \"sample\": {\"rows\": [" + rows
                + "], \"tiles\": {\"~\": 7, \"s\": 5, \"g\": 1, \"T\": 3}, \"kinds\": {\"~\": \"water\", \"T\": "
                + "\"wall\"}}}]}");
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        GeneratedLevel level = new LevelGenerator(assets, steps).generate("levelgen/coast", 9L, null);
        IntGrid g = level.grid();
        var ground = level.layers().find("ground");
        for (int y = 0; y < 30; y++) {
            for (int x = 0; x < 40; x++) {
                int t = ground.get(x, y);
                assertThat(t).isIn(1, 3, 5, 7);
                assertThat(g.get(x, y)).isEqualTo(t == 7 ? 3 : t == 3 ? 2 : 1);
            }
        }
        assertThat(g.count(3)).as("some water").isPositive();
    }
}
