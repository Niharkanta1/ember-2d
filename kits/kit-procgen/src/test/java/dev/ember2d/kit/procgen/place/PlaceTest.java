package dev.ember2d.kit.procgen.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Marks, placement rules and playability checks (F-040, I-1240). */
class PlaceTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    PlaceTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.put("levelgen/dungeon", """
                {"version": 1, "size": [60, 40], "kinds": ["empty", "floor", "wall"], "attempts": 20,
                 "steps": [{"step": "bsp", "minLeaf": 8, "roomMin": 4},
                           {"step": "marks", "start": "leftmost_floor", "exit": "farthest"},
                           {"step": "check", "minPath": 20},
                           {"step": "place", "rules": [
                              {"prefab": "bat", "density": 2, "perDepth": 1, "minFromStart": 10, "minApart": 2},
                              {"prefab": "chest", "count": [1, 2], "at": "dead_end", "path": "off"},
                              {"prefab": "torch", "count": 6, "nextTo": "wall", "layer": "lights",
                               "properties": {"radius": 4}},
                              {"prefab": "key", "count": 1, "hidden": true, "required": true}]},
                           {"step": "check", "objects": true, "marks": ["exit"], "rooms": ["room"]}]}
                """);
    }

    int[] distances(GeneratedLevel level) {
        IntGrid g = level.grid();
        int[] d = new int[g.width() * g.height()];
        GridPoint2 s = g.mark("start");
        new WalkReachability("wall").distances(g, level.kinds(), s.x, s.y, d);
        return d;
    }

    @Test
    void marksAndRulesPlaceContentWhereItBelongs() {
        for (long seed = 0; seed < 30; seed++) {
            GenParams params = new GenParams();
            params.depth = 2;
            GeneratedLevel level = generator.generate("levelgen/dungeon", seed, params);
            IntGrid g = level.grid();
            int[] d = distances(level);
            GridPoint2 start = g.mark("start");
            GridPoint2 exit = g.mark("exit");
            for (int x = 0; x < start.x; x++) {
                for (int y = 0; y < g.height(); y++) {
                    assertThat(g.get(x, y)).as("nothing left of the start").isNotEqualTo(1);
                }
            }
            int far = d[exit.y * g.width() + exit.x];
            for (int v : d) {
                assertThat(v).as("the exit is the farthest cell").isLessThanOrEqualTo(far);
            }
            assertThat(far).isGreaterThanOrEqualTo(20);
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                int x = (int) o.x;
                int y = (int) o.y;
                assertThat(g.get(x, y)).as(o.type + " on floor").isEqualTo(1);
                assertThat(d[y * g.width() + x]).as(o.type + " reachable").isGreaterThanOrEqualTo(0);
                switch (o.type) {
                    case "bat" -> assertThat(d[y * g.width() + x]).isGreaterThanOrEqualTo(10);
                    case "chest" -> {
                        int open = 0;
                        open += g.get(x + 1, y) == 1 ? 1 : 0;
                        open += g.get(x - 1, y) == 1 ? 1 : 0;
                        open += g.get(x, y + 1) == 1 ? 1 : 0;
                        open += g.get(x, y - 1) == 1 ? 1 : 0;
                        assertThat(open).as("a dead end").isEqualTo(1);
                    }
                    case "torch" -> {
                        assertThat(o.layer).isEqualTo("lights");
                        assertThat(o.properties.get("radius")).isEqualTo(4f);
                        assertThat(g.get(x + 1, y) == 2 || g.get(x - 1, y) == 2 || g.get(x, y + 1) == 2
                                || g.get(x, y - 1) == 2).isTrue();
                    }
                    case "key" -> assertThat(Placement.clear(g, new boolean[] {false, false, true}, start.x, start.y,
                            x, y)).as("out of sight of the start").isFalse();
                    default -> { }
                }
            }
            assertThat(level.objects().count("torch")).isEqualTo(6);
            assertThat(level.objects().count("key")).isEqualTo(1);
            int eligible = level.objects().count("bat");
            assertThat(eligible).as("density plus depth").isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void checksRejectLevelsUntilOnePassesOrReportTheLastReason() {
        assets.put("levelgen/impossible", """
                {"version": 1, "size": [20, 12], "kinds": ["empty", "floor", "wall"], "attempts": 4,
                 "steps": [{"step": "fill", "kind": "floor"}, {"step": "border"},
                           {"step": "rect", "x": 10, "y": 0, "w": 1, "h": 12, "kind": "wall"},
                           {"step": "mark", "name": "start", "x": 2, "y": 5},
                           {"step": "mark", "name": "exit", "x": 17, "y": 5},
                           {"step": "check"}]}
                """);
        LevelGenerationException e = catchThrowableOfType(LevelGenerationException.class,
                () -> generator.generate("levelgen/impossible", 1L, null));
        assertThat(e.reason()).isEqualTo("check: exit cannot be reached from the start");
        assertThat(e.seeds()).hasSize(4);

        assets.put("levelgen/badplace", """
                {"version": 1, "size": [10, 10], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "place", "rules": [{"count": 1}, {"prefab": "x", "at": "roof", "on": "lava"}]},
                           {"step": "marks", "exit": "nearest"}]}
                """);
        ProcgenDataException bad = catchThrowableOfType(ProcgenDataException.class,
                () -> generator.pipeline("levelgen/badplace"));
        assertThat(bad.problems()).contains("steps[0] (place): rules[0]: needs \"prefab\"",
                "steps[0] (place): rules[1]: needs \"count\" or \"density\"",
                "steps[0] (place): rules[1].on: unknown cell kind; kinds: [empty, floor, wall]",
                "steps[0] (place): rules[1].at: any, ground, ceiling, dead_end or marker:<name>");
        assertThat(bad.problems()).anyMatch(p -> p.startsWith("steps[1] (marks): exit: a rule, one of"));
    }

    @Test
    void walkingGoesRoundWalls() {
        IntGrid g = new IntGrid(5, 3);
        g.fill(1);
        g.set(2, 0, 2);
        g.set(2, 1, 2);
        int[] d = new int[15];
        new WalkReachability().distances(g, new CellKinds(List.of("empty", "floor", "wall")), 0, 0, d);
        assertThat(d[0 * 5 + 4]).as("round the wall over the top").isEqualTo(8);
        assertThat(d[0 * 5 + 2]).isEqualTo(-1);
    }
}
