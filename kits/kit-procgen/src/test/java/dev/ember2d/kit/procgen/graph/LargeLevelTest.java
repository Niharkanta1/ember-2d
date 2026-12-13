package dev.ember2d.kit.procgen.graph;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.save.SaveData;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * F-078 (I-1460): a 256 x 256 level graph with a branch (rivers merged into noise land), regions, subgraphs and roads,
 * at 128 x 128 and 256 x 256: it generates, a cooperative job spreads it over frames, the towns are reached by their
 * roads, and its save with a snapshot stays under 256 KB. Timings are printed (not asserted: machines differ).
 */
class LargeLevelTest {

    static final String TOWN = """
            {"version": 1, "size": [12, 10], "kinds": ["empty", "grass", "road", "house"],
             "nodes": [{"id": "ground", "type": "fill", "kind": "road"},
                       {"id": "blocks", "type": "cave", "in": "ground", "fill": 0.45, "smooth": 2, "minRegion": 0,
                        "floor": "road", "wall": "house"},
                       {"id": "edge", "type": "border", "in": "blocks", "kind": "grass"},
                       {"id": "square", "type": "mark", "in": "edge", "name": "square", "x": 6, "y": 5},
                       {"id": "plaza", "type": "rect", "in": "square", "x": 5, "y": 4, "w": 3, "h": 3, "kind": "road"},
                       {"id": "paint", "type": "tiles", "in": "plaza", "layer": "ground",
                        "tiles": {"grass": [3], "road": [4], "house": [5, 6]}},
                       {"id": "out", "type": "output", "in": "paint"}]}
            """;

    static String world(int size) {
        return """
                {"version": 1, "size": [%d, %d], "attempts": 5,
                 "kinds": ["empty", "water", "sand", "grass", "forest", "rock", "road", "house"],
                 "nodes": [
                   {"id": "land", "type": "noise", "mode": "map", "scale": 40, "octaves": 4,
                    "bands": [{"below": 0.38, "kind": "water"}, {"below": 0.42, "kind": "sand"},
                              {"below": 0.57, "kind": "grass"}, {"below": 0.65, "kind": "forest"},
                              {"below": 1.01, "kind": "rock"}]},
                   {"id": "bed", "type": "fill", "kind": "empty"},
                   {"id": "rivers", "type": "walk", "in": "bed", "walkers": 3, "fill": 0.02, "width": 2,
                    "floor": "water", "wall": "empty"},
                   {"id": "wet", "type": "merge", "in": {"a": "land", "b": "rivers"}, "mode": "kinds",
                    "kinds": ["water"]},
                   {"id": "zones", "type": "regions", "in": "wet", "tag": "town", "size": [14, 12], "count": 2,
                    "on": ["grass", "sand"], "coverage": 0.6, "gap": 6},
                   {"id": "ground", "type": "tiles", "in": "zones", "layer": "ground",
                    "tiles": {"water": [1], "sand": [2], "grass": [3], "forest": [7], "rock": [8]}},
                   {"id": "towns", "type": "subgraph", "in": "ground", "graph": "levelgen/town", "region": "town"},
                   {"id": "start", "type": "marks", "in": "towns", "on": "grass", "start": "center"},
                   {"id": "roads", "type": "road", "in": "start", "to": ["town#0.square", "town#1.square"],
                    "kind": "road", "costs": {"forest": 5, "rock": 9, "water": 12, "house": 40}},
                   {"id": "check", "type": "check", "in": "roads", "reach": "hike",
                    "marks": ["town#0.square", "town#1.square"]},
                   {"id": "out", "type": "output", "in": "check"}]}
                """.formatted(size, size);
    }

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final LevelGenerator generator;

    LargeLevelTest() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        steps.reach("hike", new WalkReachability("water", "forest", "rock", "house"));
        generator = new LevelGenerator(assets, steps);
        assets.put("levelgen/town", TOWN);
        assets.put("levelgen/world128", world(128));
        assets.put("levelgen/world256", world(256));
    }

    @Test
    void worldsUpTo256CellsGenerateOverFramesWithReachableTownsAndSmallSaves() {
        for (String id : new String[] {"levelgen/world128", "levelgen/world256"}) {
            long total = 0;
            long worstFrame = 0;
            int frames = 0;
            int maxBytes = 0;
            int seeds = 10;
            for (long seed = 0; seed < seeds; seed++) {
                long start = System.nanoTime();
                GenerationJob job = generator.generateAsync(id, seed, null);
                while (true) {
                    long f = System.nanoTime();
                    boolean done = job.work(8f);
                    worstFrame = Math.max(worstFrame, System.nanoTime() - f);
                    frames++;
                    if (done) {
                        break;
                    }
                }
                total += System.nanoTime() - start;
                GeneratedLevel level = job.result();
                IntGrid g = level.grid();
                int[] d = new int[g.width() * g.height()];
                GridPoint2 s = g.mark("start");
                new WalkReachability("water", "forest", "rock", "house").distances(g, level.kinds(), s.x, s.y, d);
                for (String town : new String[] {"town#0.square", "town#1.square"}) {
                    GridPoint2 t = g.mark(town);
                    assertThat(d[t.y * g.width() + t.x]).as(id + " " + seed + " " + town).isGreaterThanOrEqualTo(0);
                }
                SaveData save = new SaveData();
                save.put("level", LevelState.of(level, new GenParams()).keepSnapshot(level), LevelState.CODEC);
                maxBytes = Math.max(maxBytes, save.toJson().length());
            }
            System.out.printf(Locale.ROOT, "%s: mean %.1f ms, %.1f frames a level, longest frame %.1f ms, "
                    + "biggest save with snapshot %d KB%n", id, total / 1e6 / seeds, frames / (double) seeds,
                    worstFrame / 1e6, maxBytes / 1024);
            assertThat(maxBytes).as(id + ": save with a snapshot").isLessThan(256 * 1024);
        }
    }
}
