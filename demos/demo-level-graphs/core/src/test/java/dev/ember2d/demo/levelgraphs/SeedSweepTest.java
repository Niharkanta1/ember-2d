package dev.ember2d.demo.levelgraphs;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.check.Reachability;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The demo's three graphs over 1,000 consecutive seeds each, headless (F-072 acceptance 1, I-1401): every seed gives
 * a level; the exit and every placed object are reachable from the start (walking for the dungeons, the platformer's
 * jump for the stage) and nothing stands in a solid or forbidden cell. Also: parameters change the level, and the
 * same seed and values give the same checksum.
 */
class SeedSweepTest {

    static final int SEEDS = 1000;
    static final Reachability JUMP = new JumpReachability(3, 5, new String[] {"rock"}, new String[0]);

    final LevelGenerator generator = Levels.generator(HeadlessAssets.create());

    void sweep(String graph, Reachability reach, String... forbidden) {
        List<String> failures = new ArrayList<>();
        long worst = 0;
        long total = 0;
        int attempts = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            long start = System.nanoTime();
            GeneratedLevel level;
            try {
                level = generator.generate(graph, seed, null);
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
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                int ox = (int) Math.floor(o.x);
                int oy = (int) Math.floor(o.y);
                for (String kind : forbidden) {
                    if (g.get(ox, oy) == level.kinds().id(kind)) {
                        failures.add(seed + ": " + o.type + " in " + kind);
                    }
                }
                if (d[oy * g.width() + ox] < 0) {
                    failures.add(seed + ": " + o.type + " unreachable at " + ox + "," + oy);
                }
            }
        }
        System.out.printf(java.util.Locale.ROOT, "%s: %d seeds, mean %.2f ms, worst %.1f ms, attempts %.2f a level%n",
                graph, SEEDS, total / 1e6 / SEEDS, worst / 1e6, attempts / (double) SEEDS);
        assertThat(failures).as(graph).isEmpty();
    }

    @Test
    void convertedDungeon() {
        sweep("levelgen/dungeon_graph", new WalkReachability("wall"), "wall");
    }

    @Test
    void floodedDungeon() {
        sweep("levelgen/flooded_dungeon", new WalkReachability("wall"), "wall", "water");
    }

    @Test
    void platformer() {
        sweep("levelgen/platformer", JUMP, "rock");
    }

    @Test
    void theFloodedDungeonHasWaterAndTheTilesPaintIt() {
        int withWater = 0;
        for (long seed = 0; seed < 50; seed++) {
            GeneratedLevel level = generator.generate("levelgen/flooded_dungeon", seed, null);
            int water = level.kinds().id("water");
            int[] cells = level.grid().cells();
            boolean any = false;
            for (int c : cells) {
                any |= c == water;
            }
            withWater += any ? 1 : 0;
        }
        assertThat(withWater).as("levels with water among 50").isGreaterThan(40);
    }

    @Test
    void parametersChangeTheLevelAndTheSameValuesGiveTheSameLevel() {
        for (String graph : Levels.GRAPHS) {
            if (generator.graph(graph).params().isEmpty()) {
                continue;
            }
            long plain = generator.generate(graph, 5, null).checksum();
            GenParams p = new GenParams();
            for (var param : generator.graph(graph).params()) {
                p.values.put(param.name(), param.type() == dev.ember2d.kit.procgen.graph.GraphParam.Type.INT
                        ? Integer.toString(Math.round(param.max())) : Float.toString(param.max()));
            }
            long changed = generator.generate(graph, 5, p).checksum();
            assertThat(changed).as(graph).isNotEqualTo(plain);
            assertThat(Levels.generator(HeadlessAssets.create()).generate(graph, 5, p).checksum()).as(graph)
                    .isEqualTo(changed);
        }
    }

    @Test
    void theSameSeedGivesTheSameChecksums() {
        long[] expected = new long[Levels.GRAPHS.length];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = generator.generate(Levels.GRAPHS[i], 0x7F3A21C9L, null).checksum();
        }
        LevelGenerator fresh = Levels.generator(HeadlessAssets.create());
        for (int i = 0; i < expected.length; i++) {
            assertThat(fresh.generate(Levels.GRAPHS[i], 0x7F3A21C9L, null).checksum()).isEqualTo(expected[i]);
        }
    }
}
