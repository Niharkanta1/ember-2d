package dev.ember2d.demo.roomterrain;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.rooms.RoomGraph;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Both pipelines over 1,000 consecutive seeds, headless (F-077 acceptance 6, I-1451): every seed gives a level; the
 * exit and every placed object are reachable from the start and nothing stands in a wall; slimes stand only on the
 * rooms' enemy spots; the seamless and the pasted level of a seed have the same cells (only the tiles differ); generated
 * cave rooms are stitched in, with their stable IDs.
 */
class SeedSweepTest {

    static final int SEEDS = 1000;

    final LevelGenerator generator = Levels.generator(HeadlessAssets.create());

    @Test
    void everySeedGivesAPlayableLevelAndBothPipelinesTheSameCells() {
        List<String> failures = new ArrayList<>();
        WalkReachability walk = new WalkReachability("wall");
        int sameAttempts = 0;
        int withGenerated = 0;
        long[] nanos = new long[Levels.IDS.length];
        for (long seed = 0; seed < SEEDS; seed++) {
            GeneratedLevel[] levels = new GeneratedLevel[Levels.IDS.length];
            for (int i = 0; i < Levels.IDS.length; i++) {
                long start = System.nanoTime();
                try {
                    levels[i] = generator.generate(Levels.IDS[i], seed, null);
                } catch (LevelGenerationException e) {
                    failures.add(Levels.IDS[i] + " " + seed + ": " + e.reason());
                    continue;
                }
                nanos[i] += System.nanoTime() - start;
                check(Levels.IDS[i] + " " + seed, levels[i], walk, failures);
            }
            GeneratedLevel seamless = levels[0];
            GeneratedLevel pasted = levels[1];
            if (seamless == null || pasted == null) {
                continue;
            }
            if (seamless.attempts() == pasted.attempts()) {
                sameAttempts++;
                if (!Arrays.equals(seamless.grid().cells(), pasted.grid().cells())) {
                    failures.add(seed + ": the seamless and pasted levels have different cells");
                }
            }
            RoomGraph graph = seamless.shared("rooms");
            boolean generated = false;
            for (RoomGraph.Node n : graph.nodes()) {
                if (n.room.id().startsWith("gen:")) {
                    generated = true;
                    if (!n.room.id().matches("gen:levelgen/cave_room/[01]")) {
                        failures.add(seed + ": generated room ID " + n.room.id());
                    }
                }
            }
            withGenerated += generated ? 1 : 0;
        }
        for (int i = 0; i < Levels.IDS.length; i++) {
            System.out.printf(Locale.ROOT, "%s: %d seeds, mean %.2f ms%n", Levels.IDS[i], SEEDS,
                    nanos[i] / 1e6 / SEEDS);
        }
        assertThat(failures).isEmpty();
        assertThat(sameAttempts).as("seeds whose two levels took the same attempts").isGreaterThan(SEEDS * 9 / 10);
        assertThat(withGenerated).as("levels with a generated cave room").isGreaterThan(SEEDS / 2);
    }

    static void check(String what, GeneratedLevel level, WalkReachability walk, List<String> failures) {
        IntGrid g = level.grid();
        GridPoint2 s = g.mark("start");
        GridPoint2 x = g.mark("exit");
        int[] d = new int[g.width() * g.height()];
        walk.distances(g, level.kinds(), s.x, s.y, d);
        if (d[x.y * g.width() + x.x] < 0) {
            failures.add(what + ": exit unreachable");
        }
        int wall = level.kinds().id("wall");
        List<String> spots = new ArrayList<>();
        for (PlacedObjects.PlacedObject m : level.markers()) {
            spots.add((int) Math.floor(m.x) + "," + (int) Math.floor(m.y));
        }
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            if (o.layer.equals("markers")) {
                continue;
            }
            int ox = (int) Math.floor(o.x);
            int oy = (int) Math.floor(o.y);
            if (g.get(ox, oy) == wall) {
                failures.add(what + ": " + o.type + " in a wall at " + ox + "," + oy);
            }
            if (d[oy * g.width() + ox] < 0) {
                failures.add(what + ": " + o.type + " unreachable at " + ox + "," + oy);
            }
            if (o.type.equals("enemy/slime") && !spots.contains(ox + "," + oy)) {
                failures.add(what + ": a slime off the enemy spots at " + ox + "," + oy);
            }
        }
    }
}
