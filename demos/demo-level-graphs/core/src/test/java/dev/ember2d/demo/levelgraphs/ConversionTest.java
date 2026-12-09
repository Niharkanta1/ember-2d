package dev.ember2d.demo.levelgraphs;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.PipelineGraphs;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/**
 * Converted pipelines (F-072 acceptance 3, I-1401): demo-procgen's four pipelines, copied unchanged, converted to
 * graphs give the same levels (checksum, attempts, object IDs) for seeds 0 to 999 and the demo's seed; the stored
 * dungeon graph is exactly the conversion of the dungeon pipeline.
 */
class ConversionTest {

    static final int SEEDS = 1000;

    final LevelGenerator generator = Levels.generator(HeadlessAssets.create());

    private static JsonValue read(String id) {
        String file = id + (id.endsWith("_graph") ? ".graph.json" : ".gen.json");
        try {
            return new JsonReader().parse(java.nio.file.Files.readString(HeadlessAssets.ASSETS.resolve(file)));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"levelgen/dungeon", "levelgen/cave", "levelgen/rooms", "levelgen/town"})
    void aConvertedPipelineMakesTheSameLevels(String pipeline) {
        LevelGraph graph = LevelGraph.parse(PipelineGraphs.convert(read(pipeline)), pipeline + "_converted", null,
                generator.steps());
        List<String> differences = new ArrayList<>();
        List<Long> seeds = new ArrayList<>();
        for (long seed = 0; seed < SEEDS; seed++) {
            seeds.add(seed);
        }
        seeds.add(0x7F3A21C9L);
        for (long seed : seeds) {
            String expected = describe(() -> generator.generate(pipeline, seed, null));
            String actual = describe(() -> {
                GenerationJob job = generator.generateAsync(graph, seed, null, GraphRun.defaults());
                job.finishNow();
                return job.result();
            });
            if (!expected.equals(actual)) {
                differences.add(seed + ": pipeline " + expected + " / graph " + actual);
            }
        }
        assertThat(differences).as(pipeline).isEmpty();
    }

    /** Checksum, attempts and object IDs of a level, or the failure reason. */
    private static String describe(java.util.function.Supplier<GeneratedLevel> make) {
        try {
            GeneratedLevel level = make.get();
            StringBuilder ids = new StringBuilder();
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                ids.append(o.genId).append(',');
            }
            return Long.toHexString(level.checksum()) + " x" + level.attempts() + " [" + ids + "]";
        } catch (LevelGenerationException e) {
            return "failed: " + e.reason();
        }
    }

    @Test
    void theStoredDungeonGraphIsTheConversionOfTheDungeonPipeline() {
        JsonValue converted = PipelineGraphs.convert(read("levelgen/dungeon"));
        JsonValue stored = read("levelgen/dungeon_graph");
        assertThat(stored.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json))
                .isEqualTo(converted.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json));
    }
}
