package dev.ember2d.kit.procgen.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.graph.internal.SubgraphNode;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * F-078 (I-1460): the {@code subgraph} node runs a graph inside regions at their size with a derived seed and merges the
 * result like {@code merge} mode {@code rect}; the {@code regions} step marks regions out; cycles and chains deeper than
 * 4 are rejected when the outer graph loads; a region smaller than the graph's size fails the attempt.
 */
class SubgraphTest {

    /** A town at least 6 x 6: roads walked through grass, a square mark, ground tiles, a few people on the roads. */
    static final String TOWN = """
            {"version": 1, "size": [6, 6], "kinds": ["empty", "grass", "road"],
             "params": [{"name": "streets", "type": "float", "default": 0.3, "min": 0.05, "max": 0.6}],
             "nodes": [{"id": "g", "type": "fill", "kind": "grass"},
                       {"id": "streets", "type": "walk", "in": "g", "fill": {"$": "streets"}, "floor": "road",
                        "wall": "grass"},
                       {"id": "sq", "type": "mark", "in": "streets", "name": "square", "x": 2, "y": 2},
                       {"id": "paint", "type": "tiles", "in": "sq", "layer": "ground",
                        "tiles": {"grass": [1], "road": [2]}},
                       {"id": "people", "type": "place", "in": "paint",
                        "rules": [{"prefab": "npc", "count": [1, 3], "on": "road"}]},
                       {"id": "out", "type": "output", "in": "people"}]}
            """;

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    SubgraphTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.put("levelgen/town", TOWN);
        assets.put("levelgen/island", parent("[30, 24]", """
                {"id": "sea", "type": "fill", "kind": "water"},
                {"id": "towns", "type": "subgraph", "in": "sea", "graph": "levelgen/town", "rect": [5, 4, 12, 10],
                 "params": {"streets": {"$": "streets"}}},
                {"id": "out", "type": "output", "in": "towns"}"""));
        assets.put("levelgen/land", parent("[60, 40]", """
                {"id": "land", "type": "fill", "kind": "grass"},
                {"id": "zones", "type": "regions", "in": "land", "tag": "town", "size": [12, 10], "count": 2,
                 "on": ["grass"]},
                {"id": "towns", "type": "subgraph", "in": "zones", "graph": "levelgen/town", "region": "town"},
                {"id": "out", "type": "output", "in": "towns"}"""));
    }

    static String parent(String size, String nodes) {
        return "{\"version\": 1, \"size\": " + size + ", \"kinds\": [\"empty\", \"water\", \"grass\", \"road\"], "
                + "\"params\": [{\"name\": \"streets\", \"type\": \"float\", \"default\": 0.3}], "
                + "\"nodes\": [" + nodes + "]}";
    }

    @Test
    void aSubgraphEqualsTheGraphGeneratedAloneAtTheRegionsSizeAndMergedInTheRect() {
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/island", seed, null);
            GenParams p = new GenParams();
            p.values.put("streets", "0.3");
            GenerationJob job = generator.generateAsync(generator.graph("levelgen/town").resized(12, 10),
                    SubgraphNode.seed(level.attemptSeed(), "towns", 0), p, GraphRun.defaults());
            job.finishNow();
            GeneratedLevel alone = job.result();
            IntGrid g = level.grid();
            TileLayers.Layer ground = level.layers().find("ground");
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    boolean in = x >= 5 && y >= 4 && x < 17 && y < 14;
                    String kind = level.kinds().name(g.get(x, y));
                    assertThat(kind).as(seed + ": " + x + "," + y).isEqualTo(in
                            ? alone.kinds().name(alone.grid().get(x - 5, y - 4)) : "water");
                    assertThat(ground.get(x, y)).isEqualTo(in ? alone.layers().find("ground").get(x - 5, y - 4) : 0);
                }
            }
            List<String> expected = new ArrayList<>();
            for (PlacedObjects.PlacedObject o : alone.objects().all()) {
                expected.add(o.type + " " + (o.x + 5) + "," + (o.y + 4) + " towns#0/" + o.genId);
            }
            List<String> actual = new ArrayList<>();
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                actual.add(o.type + " " + o.x + "," + o.y + " " + o.genId);
            }
            assertThat(actual).isNotEmpty().isEqualTo(expected);
            GridPoint2 square = g.mark("towns#0.square");
            assertThat(square).isEqualTo(new GridPoint2(7, 6));
            assertThat(generator.generate("levelgen/island", seed, null).checksum()).isEqualTo(level.checksum());
        }
    }

    @Test
    void parametersReachTheSubgraph() {
        GenParams few = new GenParams();
        few.values.put("streets", "0.05");
        GenParams many = new GenParams();
        many.values.put("streets", "0.6");
        int road = 3;
        assertThat(count(generator.generate("levelgen/island", 3, many), road))
                .isGreaterThan(count(generator.generate("levelgen/island", 3, few), road));
    }

    static int count(GeneratedLevel level, int kind) {
        int n = 0;
        for (int c : level.grid().cells()) {
            n += c == kind ? 1 : 0;
        }
        return n;
    }

    @Test
    void everyTaggedRegionGetsItsOwnTownWithPrefixedMarks() {
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/land", seed, null);
            List<IntGrid.Region> towns = new ArrayList<>();
            for (IntGrid.Region r : level.grid().regions()) {
                if (r.tag.equals("town")) {
                    towns.add(r);
                }
            }
            assertThat(towns).hasSize(2);
            for (int k = 0; k < 2; k++) {
                GridPoint2 sq = level.grid().mark("town#" + k + ".square");
                assertThat(sq).as(seed + " town " + k).isEqualTo(new GridPoint2(towns.get(k).x + 2,
                        towns.get(k).y + 2));
            }
            assertThat(level.objects().all()).allSatisfy(o -> assertThat(o.genId).matches("towns#[01]/people/\\d+"));
        }
    }

    @Test
    void cyclesAndDeepChainsAreRejectedWhenTheGraphLoads() {
        assets.put("cyc/a", parent("[20, 20]", sub("cyc/b")));
        assets.put("cyc/b", parent("[20, 20]", sub("cyc/a")));
        assertThatThrownBy(() -> generator.graph("cyc/a")).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("cycle: cyc/a -> cyc/b -> cyc/a");
        for (int i = 0; i < 5; i++) {
            assets.put("deep/" + i, parent("[20, 20]", sub("deep/" + (i + 1))));
        }
        assets.put("deep/5", parent("[20, 20]", """
                {"id": "base", "type": "fill", "kind": "grass"},
                {"id": "out", "type": "output", "in": "base"}"""));
        assertThatThrownBy(() -> generator.graph("deep/0")).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("deeper than 4: deep/0 -> deep/1 -> deep/2 -> deep/3 -> deep/4 -> deep/5");
        assertThat(generator.graph("deep/1").id()).as("four deep is allowed").isEqualTo("deep/1");
    }

    static String sub(String graph) {
        return "{\"id\": \"base\", \"type\": \"fill\", \"kind\": \"grass\"}, {\"id\": \"inner\", \"type\": "
                + "\"subgraph\", \"in\": \"base\", \"graph\": \"" + graph + "\", \"rect\": [0, 0, 20, 20]}, "
                + "{\"id\": \"out\", \"type\": \"output\", \"in\": \"inner\"}";
    }

    @Test
    void aRegionSmallerThanTheGraphFailsTheAttemptAndUnknownKindsAreErrors() {
        assets.put("levelgen/tiny", parent("[20, 20]", """
                {"id": "sea", "type": "fill", "kind": "water"},
                {"id": "towns", "type": "subgraph", "in": "sea", "graph": "levelgen/town", "rect": [0, 0, 5, 9]},
                {"id": "out", "type": "output", "in": "towns"}"""));
        assertThatThrownBy(() -> generator.generate("levelgen/tiny", 1, null))
                .isInstanceOf(LevelGenerationException.class)
                .hasMessageContaining("towns#0 is 5 x 9 cells; the graph \"levelgen/town\" needs at least 6 x 6");
        assets.put("levelgen/lava", TOWN.replace("\"road\"]", "\"road\", \"lava\"]"));
        assets.put("levelgen/hot", parent("[20, 20]", """
                {"id": "sea", "type": "fill", "kind": "water"},
                {"id": "towns", "type": "subgraph", "in": "sea", "graph": "levelgen/lava", "rect": [0, 0, 8, 8]},
                {"id": "out", "type": "output", "in": "towns"}"""));
        assertThatThrownBy(() -> generator.generate("levelgen/hot", 1, null))
                .hasMessageContaining("the cell kind \"lava\", which this graph does not");
    }
}
