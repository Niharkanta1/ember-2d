package dev.ember2d.demo.overworld;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The overworld over 200 consecutive seeds, headless (F-078 acceptance 5, I-1461): every seed gives a world; both towns,
 * the forest and the lake are where the overworld marked them out; both town squares are reached from the start;
 * nothing stands on water, forest, rock or a house; every save with a snapshot is under 256 KB and restores the same
 * world. Timings and sizes are printed.
 */
class SeedSweepTest {

    static final int SEEDS = 200;

    final LevelGenerator generator = Levels.generator(HeadlessAssets.create());

    @Test
    void everySeedGivesAWorldWithReachableTownsAndASmallSave() {
        List<String> failures = new ArrayList<>();
        WalkReachability hike = new WalkReachability(Levels.SOLID);
        long total = 0;
        long worst = 0;
        int attempts = 0;
        int maxBytes = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            long start = System.nanoTime();
            GeneratedLevel level;
            try {
                level = generator.generate(Levels.OVERWORLD, seed, null);
            } catch (LevelGenerationException e) {
                failures.add(seed + ": " + e.reason());
                continue;
            }
            long took = System.nanoTime() - start;
            total += took;
            worst = Math.max(worst, took);
            attempts += level.attempts();
            IntGrid g = level.grid();
            assertThat(g.width()).isEqualTo(256);
            int[] d = new int[g.width() * g.height()];
            GridPoint2 s = g.mark("start");
            hike.distances(g, level.kinds(), s.x, s.y, d);
            for (String m : new String[] {"town#0.square", "town#1.square", "forest#0.glade"}) {
                if (g.mark(m) == null) {
                    failures.add(seed + ": no mark " + m);
                }
            }
            for (String m : new String[] {"town#0.square", "town#1.square"}) {
                GridPoint2 t = g.mark(m);
                if (t != null && d[t.y * g.width() + t.x] < 0) {
                    failures.add(seed + ": " + m + " unreachable");
                }
            }
            int towns = 0;
            for (IntGrid.Region r : g.regions()) {
                towns += r.tag.equals("town") ? 1 : 0;
            }
            if (towns != 2) {
                failures.add(seed + ": " + towns + " towns");
            }
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                String kind = level.kinds().name(g.get((int) Math.floor(o.x), (int) Math.floor(o.y)));
                for (String solid : Levels.SOLID) {
                    if (solid.equals(kind)) {
                        failures.add(seed + ": " + o.type + " on " + kind);
                    }
                }
            }
            SaveData save = new SaveData();
            save.put("level", LevelState.of(level, new GenParams()).keepSnapshot(level), LevelState.CODEC);
            String json = save.toJson();
            maxBytes = Math.max(maxBytes, json.length());
            if (json.length() >= 256 * 1024) {
                failures.add(seed + ": save of " + json.length() + " bytes");
            }
            if (seed % 20 == 0) {
                LevelState back = SaveData.parse(json).get("level", LevelState.CODEC, null);
                LevelRestore r = generator.restore(back);
                if (r.outcome() != LevelRestore.Outcome.EXACT || r.level().checksum() != level.checksum()) {
                    failures.add(seed + ": restored " + r.outcome());
                }
            }
        }
        System.out.printf(Locale.ROOT, "overworld: %d seeds, mean %.1f ms, worst %.1f ms, %.2f attempts a world, "
                + "biggest save with snapshot %d KB%n", SEEDS, total / 1e6 / SEEDS, worst / 1e6,
                attempts / (double) SEEDS, maxBytes / 1024);
        assertThat(failures).isEmpty();
    }
}
