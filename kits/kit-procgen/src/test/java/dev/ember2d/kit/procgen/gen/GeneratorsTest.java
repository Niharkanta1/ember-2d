package dev.ember2d.kit.procgen.gen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.grid.GridRegions;
import dev.ember2d.kit.procgen.grid.IntGrid;
import org.junit.jupiter.api.Test;

/** Shape generators: caves, BSP rooms, walkers, noise (F-040, I-1210). */
class GeneratorsTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;
    final GridRegions regions = new GridRegions();

    GeneratorsTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
    }

    GeneratedLevel run(String size, String step, long seed) {
        String id = "levelgen/t" + Math.abs((size + step).hashCode());
        assets.put(id, "{\"version\": 1, \"size\": " + size + ", \"kinds\": [\"empty\", \"floor\", \"wall\", "
                + "\"water\", \"grass\"], \"steps\": [" + step + "], \"attempts\": 20}");
        return generator.generate(id, seed, null);
    }

    int floorRegions(IntGrid g) {
        return regions.label(g, GridRegions.mask(1));
    }

    static boolean frameIsWall(IntGrid g) {
        for (int x = 0; x < g.width(); x++) {
            if (g.get(x, 0) != 2 || g.get(x, g.height() - 1) != 2) {
                return false;
            }
        }
        for (int y = 0; y < g.height(); y++) {
            if (g.get(0, y) != 2 || g.get(g.width() - 1, y) != 2) {
                return false;
            }
        }
        return true;
    }

    @Test
    void cavesAreOneConnectedCaveInsideAFrame() {
        for (long seed = 0; seed < 30; seed++) {
            IntGrid g = run("[64, 48]", "{\"step\": \"cave\", \"fill\": 0.47, \"smooth\": 5, \"minRegion\": 30}", seed)
                    .grid();
            assertThat(frameIsWall(g)).isTrue();
            assertThat(floorRegions(g)).as("seed " + seed).isEqualTo(1);
            assertThat(g.count(1)).isGreaterThan(64 * 48 / 5);
        }
        IntGrid kept = run("[64, 48]", "{\"step\": \"cave\", \"connect\": false}", 4L).grid();
        assertThat(floorRegions(kept)).isEqualTo(1);
    }

    @Test
    void bspRoomsSitApartInsideTheGridAndAreAllJoined() {
        for (long seed = 0; seed < 30; seed++) {
            GeneratedLevel level = run("[60, 40]", "{\"step\": \"bsp\", \"minLeaf\": 9, \"roomMin\": 4}", seed);
            IntGrid g = level.grid();
            assertThat(g.regions().size).isGreaterThanOrEqualTo(4);
            for (int i = 0; i < g.regions().size; i++) {
                IntGrid.Region a = g.regions().get(i);
                assertThat(a.tag).isEqualTo("room");
                assertThat(a.x).isGreaterThanOrEqualTo(1);
                assertThat(a.x + a.width).isLessThanOrEqualTo(59);
                for (int j = i + 1; j < g.regions().size; j++) {
                    IntGrid.Region b = g.regions().get(j);
                    boolean apart = a.x + a.width <= b.x || b.x + b.width <= a.x || a.y + a.height <= b.y
                            || b.y + b.height <= a.y;
                    assertThat(apart).as("rooms " + i + " and " + j + " overlap").isTrue();
                }
                for (int y = a.y; y < a.y + a.height; y++) {
                    for (int x = a.x; x < a.x + a.width; x++) {
                        assertThat(g.get(x, y)).isEqualTo(1);
                    }
                }
            }
            assertThat(frameIsWall(g)).isTrue();
            assertThat(floorRegions(g)).as("seed " + seed).isEqualTo(1);
        }
    }

    @Test
    void walkersCarveTheTargetShare() {
        for (long seed = 0; seed < 20; seed++) {
            IntGrid g = run("[50, 40]", "{\"step\": \"walk\", \"walkers\": 2, \"fill\": 0.3, \"branch\": 0.05}", seed)
                    .grid();
            assertThat(g.count(1)).isGreaterThanOrEqualTo(Math.round(48 * 38 * 0.3f));
            assertThat(frameIsWall(g)).isTrue();
            assertThat(floorRegions(g)).as("walkers stay connected").isEqualTo(1);
            assertThat(g.mark("walk_start")).isNotNull();
        }
    }

    @Test
    void noiseMakesSurfacesAndBands() {
        IntGrid g = run("[80, 30]", "{\"step\": \"noise\", \"base\": 0.4, \"amplitude\": 0.2, \"scale\": 10}", 3L)
                .grid();
        int lowest = Integer.MAX_VALUE;
        int highest = 0;
        for (int x = 0; x < g.width(); x++) {
            int s = NoiseStep.surfaceY(g, x, 2);
            assertThat(s).isBetween(1, 28);
            for (int y = s; y < g.height(); y++) {
                assertThat(g.get(x, y)).as("air above the surface").isZero();
            }
            lowest = Math.min(lowest, s);
            highest = Math.max(highest, s);
        }
        assertThat(highest - lowest).as("the surface rolls").isGreaterThan(2);
        IntGrid map = run("[40, 40]", "{\"step\": \"noise\", \"mode\": \"map\", \"scale\": 8, \"bands\": ["
                + "{\"below\": 0.4, \"kind\": \"water\"}, {\"below\": 1.01, \"kind\": \"grass\"}]}", 3L).grid();
        assertThat(map.count(3)).isPositive();
        assertThat(map.count(4)).isPositive();
        assertThat(map.count(3) + map.count(4)).isEqualTo(1600);
        ValueNoise n = new ValueNoise(1L);
        assertThat(n.lattice(3, 4)).isEqualTo(new ValueNoise(1L).lattice(3, 4)).isBetween(0f, 1f);
        assertThat(n.sample(3f, 4f)).isEqualTo(n.lattice(3, 4));
    }

    @Test
    void everyGeneratorIsDeterministic() {
        String[] steps = {"{\"step\": \"cave\"}", "{\"step\": \"bsp\"}", "{\"step\": \"walk\"}",
            "{\"step\": \"noise\"}"};
        for (String s : steps) {
            assertThat(run("[48, 32]", s, 11L).checksum()).as(s).isEqualTo(run("[48, 32]", s, 11L).checksum())
                    .isNotEqualTo(run("[48, 32]", s, 12L).checksum());
        }
    }
}
