package dev.ember2d.kit.procgen.gen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.grid.IntGrid;
import org.junit.jupiter.api.Test;

/**
 * F-078 (I-1460): {@code regions} marks out non-overlapping tagged rectangles on the wanted kinds; {@code road} carves
 * the cheapest way between marks, crossing expensive kinds only where it must and never a kind that costs 0.
 */
class RoadAndRegionsTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final LevelGenerator generator;

    RoadAndRegionsTest() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
    }

    static String pipeline(String steps) {
        return "{\"version\": 1, \"size\": [40, 30], \"kinds\": [\"empty\", \"grass\", \"water\", \"road\", "
                + "\"wall\"], \"attempts\": 1, \"steps\": [" + steps + "]}";
    }

    @Test
    void regionsDoNotOverlapAndLieOnTheWantedKinds() {
        assets.put("levelgen/zones", pipeline("""
                {"step": "fill", "kind": "water"},
                {"step": "rect", "x": 2, "y": 2, "w": 30, "h": 20, "kind": "grass"},
                {"step": "regions", "tag": "town", "size": [8, 6], "count": [2, 3], "on": ["grass"],
                 "coverage": 1, "gap": 2}"""));
        for (long seed = 0; seed < 30; seed++) {
            GeneratedLevel level = generator.generate("levelgen/zones", seed, null);
            var regions = level.grid().regions();
            assertThat(regions.size).isBetween(2, 3);
            for (int a = 0; a < regions.size; a++) {
                IntGrid.Region r = regions.get(a);
                assertThat(r.tag).isEqualTo("town");
                assertThat(r.x >= 2 && r.y >= 2 && r.x + r.width <= 32 && r.y + r.height <= 22).as("on grass")
                        .isTrue();
                for (int b = a + 1; b < regions.size; b++) {
                    IntGrid.Region o = regions.get(b);
                    boolean apart = r.x + r.width + 2 <= o.x || o.x + o.width + 2 <= r.x
                            || r.y + r.height + 2 <= o.y || o.y + o.height + 2 <= r.y;
                    assertThat(apart).as(seed + ": regions keep their gap").isTrue();
                }
            }
        }
        assets.put("levelgen/full", pipeline("""
                {"step": "fill", "kind": "water"},
                {"step": "regions", "tag": "town", "size": [8, 6], "count": 1, "on": ["grass"]}"""));
        assertThatThrownBy(() -> generator.generate("levelgen/full", 1, null))
                .isInstanceOf(LevelGenerationException.class).hasMessageContaining("placed 0 of at least 1");
    }

    @Test
    void aRoadTakesTheCheapestWayAndBridgesOnlyWhereItMust() {
        // grass, a wall at x = 10 up to y = 24 and a river at x = 20, 21: round the wall, one bridge
        assets.put("levelgen/river", pipeline("""
                {"step": "fill", "kind": "grass"},
                {"step": "rect", "x": 20, "y": 0, "w": 2, "h": 30, "kind": "water"},
                {"step": "rect", "x": 10, "y": 0, "w": 1, "h": 25, "kind": "wall"},
                {"step": "mark", "name": "start", "x": 2, "y": 10},
                {"step": "mark", "name": "town", "x": 35, "y": 10},
                {"step": "road", "to": ["town"], "kind": "road", "costs": {"water": 10, "wall": 0}}"""));
        GeneratedLevel level = generator.generate("levelgen/river", 1, null);
        IntGrid g = level.grid();
        int road = level.kinds().id("road");
        int water = 0;
        int cells = 0;
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                if (g.get(x, y) == road) {
                    cells++;
                    water += x == 20 || x == 21 ? 1 : 0;
                    assertThat(x == 10 && y < 25).as("never through the wall").isFalse();
                }
            }
        }
        assertThat(water).as("one bridge, two cells wide river").isEqualTo(2);
        // round the wall's end at y = 25: 2..10 across, up to 25 and back down is the cheapest
        assertThat(cells).isEqualTo(34 + 2 * 15);
        assertThat(g.get(2, 10)).isEqualTo(road);
        assertThat(g.get(35, 10)).isEqualTo(road);
        assertThat(generator.generate("levelgen/river", 1, null).checksum()).isEqualTo(level.checksum());

        assets.put("levelgen/walled", pipeline("""
                {"step": "fill", "kind": "grass"},
                {"step": "rect", "x": 10, "y": 0, "w": 1, "h": 30, "kind": "wall"},
                {"step": "mark", "name": "start", "x": 2, "y": 10},
                {"step": "mark", "name": "town", "x": 35, "y": 10},
                {"step": "road", "to": ["town", "nowhere"], "kind": "road", "costs": {"wall": 0}}"""));
        assertThatThrownBy(() -> generator.generate("levelgen/walled", 1, null))
                .isInstanceOf(LevelGenerationException.class)
                .hasMessageContaining("no way for a road from \"start\" to \"town\"");
        assets.put("levelgen/bad", pipeline("""
                {"step": "road", "to": [], "kind": "road", "costs": {"mud": 2}}"""));
        assertThatThrownBy(() -> generator.pipeline("levelgen/bad")).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("to: required").hasMessageContaining("unknown cell kind \"mud\"");
    }
}
