package dev.ember2d.kit.procgen.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pipeline conversion (F-072): a converted pipeline gives the same level as the pipeline for every seed. */
class PipelineGraphsTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    PipelineGraphsTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
    }

    static final String DUNGEON = """
            {"version": 1, "size": [60, 40], "kinds": ["empty", "floor", "wall"], "attempts": 20,
             "steps": [{"step": "bsp", "minLeaf": 8, "roomMin": 4},
                       {"step": "marks", "start": "leftmost_floor", "exit": "farthest"},
                       {"step": "check", "minPath": 20},
                       {"step": "place", "rules": [
                          {"prefab": "bat", "density": 2, "perDepth": 1, "minFromStart": 10, "minApart": 2},
                          {"prefab": "chest", "count": [1, 2], "at": "dead_end", "path": "off"},
                          {"prefab": "torch", "count": 6, "nextTo": "wall", "layer": "lights",
                           "properties": {"radius": 4}}]},
                       {"step": "check", "objects": true, "marks": ["exit"], "rooms": ["room"]}]}
            """;
    static final String CAVE = """
            {"version": 1, "size": [48, 32], "kinds": ["empty", "floor", "wall"], "attempts": 10,
             "steps": [{"step": "cave", "fill": 0.47, "smooth": 4},
                       {"step": "border"},
                       {"step": "marks", "start": "leftmost_floor", "exit": "farthest"},
                       {"step": "check", "minPath": 25}]}
            """;
    static final String TERRAIN = """
            {"version": 1, "size": [64, 24], "kinds": ["empty", "floor", "wall"], "attempts": 5,
             "steps": [{"step": "noise"},
                       {"step": "walk"}]}
            """;

    void compare(String name, String pipelineJson, int seeds) {
        assets.put("levelgen/" + name + "_p", pipelineJson);
        JsonValue graph = PipelineGraphs.convert(new JsonReader().parse(pipelineJson));
        assets.put("levelgen/" + name + "_g", graph.toJson(JsonWriter.OutputType.json));
        for (long s = 0; s < seeds; s++) {
            long seed = s;
            GenParams params = new GenParams();
            params.depth = (int) (seed % 4);
            GeneratedLevel p;
            try {
                p = generator.generate("levelgen/" + name + "_p", seed, params);
            } catch (LevelGenerationException e) {
                assertThatThrownBy(() -> generator.generate("levelgen/" + name + "_g", seed, params))
                        .isInstanceOf(LevelGenerationException.class);
                continue;
            }
            GeneratedLevel g = generator.generate("levelgen/" + name + "_g", seed, params);
            assertThat(g.checksum()).as(name + " seed " + seed).isEqualTo(p.checksum());
            assertThat(g.attempts()).isEqualTo(p.attempts());
            assertThat(genIds(g)).isEqualTo(genIds(p));
        }
    }

    static List<String> genIds(GeneratedLevel l) {
        List<String> out = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : l.objects().all()) {
            out.add(o.genId);
        }
        return out;
    }

    @Test
    void convertedPipelinesGiveTheSameLevelsAsThePipelines() {
        compare("dungeon", DUNGEON, 200);
        compare("cave", CAVE, 200);
        compare("terrain", TERRAIN, 100);
    }

    @Test
    void theGraphIsAChainOfIndexedNodesEndingInOutput() {
        JsonValue g = PipelineGraphs.convert(new JsonReader().parse(CAVE));
        assertThat(g.has("steps")).isFalse();
        assertThat(g.get("size").asIntArray()).containsExactly(48, 32);
        assertThat(g.getInt("attempts")).isEqualTo(10);
        LevelGraph graph = LevelGraph.parse(g, "levelgen/cave", "cave.graph.json", steps);
        assertThat(graph.runOrder()).containsExactly("0:cave", "1:border", "2:marks", "3:check", "out");
        assertThat(graph.node("1:border").inputs()).containsExactly("0:cave");
        assertThat(graph.node("0:cave").inputs()).isEmpty();
        assertThat(graph.node("2:marks").editorX()).isEqualTo(440f);
        assertThat(graph.node("out").editorX()).isEqualTo(880f);
        assertThat(graph.node("0:cave").params().getFloat("fill")).isEqualTo(0.47f);
        assertThat(graph.node("0:cave").params().has("step")).isFalse();
    }

    @Test
    void pipelinesWithReservedFieldsCannotBeConverted() {
        assertThatThrownBy(() -> PipelineGraphs.convert(new JsonReader().parse(
                "{\"version\": 1, \"steps\": [{\"step\": \"fill\", \"label\": \"x\"}, {\"kind\": \"floor\"}]}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("steps[0].label: a field name level graphs reserve")
                .hasMessageContaining("steps[1]: no \"step\" name");
    }
}
