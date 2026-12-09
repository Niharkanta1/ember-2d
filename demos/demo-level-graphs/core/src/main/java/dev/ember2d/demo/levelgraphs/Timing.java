package dev.ember2d.demo.levelgraphs;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.PipelineGraphs;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Generation timings (F-072, I-1401): each graph or pipeline over consecutive seeds, every attempt counted (failed
 * checks included), the data work only (no map building), and the mean time of every node of the kept attempt. The
 * demo's "Time" button and the seed sweep use it.
 */
final class Timing {

    private Timing() {
    }

    /** Per ID one line (seeds, mean and worst milliseconds, attempts a level, failures) and one line of node means. */
    static String run(LevelGenerator generator, String[] ids, int seeds) {
        StringBuilder out = new StringBuilder();
        for (String id : ids) {
            long total = 0;
            long worst = 0;
            int attempts = 0;
            int failed = 0;
            Map<String, Long> nodes = new LinkedHashMap<>();
            for (long seed = 0; seed < seeds; seed++) {
                long start = System.nanoTime();
                try {
                    GeneratedLevel level = generator.generate(id, seed, null);
                    attempts += level.attempts();
                    for (int i = 0; i < level.stepCount(); i++) {
                        nodes.merge(level.stepName(i), level.stepNanos(i), Long::sum);
                    }
                } catch (LevelGenerationException e) {
                    failed++;
                }
                long took = System.nanoTime() - start;
                total += took;
                worst = Math.max(worst, took);
            }
            int made = Math.max(1, seeds - failed);
            out.append(String.format(Locale.ROOT, "%s: %d seeds, mean %.2f ms, worst %.1f ms, %.2f attempts, %d failed%n",
                    id, seeds, total / 1e6 / seeds, worst / 1e6, attempts / (double) made, failed));
            StringBuilder line = new StringBuilder("  nodes:");
            for (Map.Entry<String, Long> e : nodes.entrySet()) {
                line.append(String.format(Locale.ROOT, " %s %.3f", e.getKey(), e.getValue() / 1e6 / made));
            }
            out.append(line).append(" ms\n");
        }
        return out.toString();
    }

    /**
     * The evaluation overhead of a linear graph (F-072 performance): each pipeline and its conversion over the same
     * seeds, after a warm-up, in rounds that alternate which runs first; the best round of each is compared.
     */
    static String overhead(LevelGenerator generator, String[] pipelines, int seeds, int rounds) {
        StringBuilder out = new StringBuilder();
        for (String id : pipelines) {
            LevelGraph graph = LevelGraph.parse(PipelineGraphs.convert(generator.assets().get(id, JsonValue.class)),
                    id + "#graph", null, generator.steps());
            time(generator, id, null, seeds);
            time(generator, id, graph, seeds);
            long bestPipeline = Long.MAX_VALUE;
            long bestGraph = Long.MAX_VALUE;
            for (int r = 0; r < rounds; r++) {   // alternating which goes first, so neither pays the other's garbage
                if (r % 2 == 0) {
                    bestPipeline = Math.min(bestPipeline, time(generator, id, null, seeds));
                    bestGraph = Math.min(bestGraph, time(generator, id, graph, seeds));
                } else {
                    bestGraph = Math.min(bestGraph, time(generator, id, graph, seeds));
                    bestPipeline = Math.min(bestPipeline, time(generator, id, null, seeds));
                }
            }
            out.append(String.format(Locale.ROOT, "%s: pipeline %.3f ms, graph %.3f ms a level, overhead %+.1f %%%n", id,
                    bestPipeline / 1e6 / seeds, bestGraph / 1e6 / seeds, (bestGraph - bestPipeline) * 100.0
                    / bestPipeline));
        }
        return out.toString();
    }

    /** Nanoseconds for seeds 0 to n - 1 of a pipeline, or of a parsed graph when {@code graph} is not null. */
    private static long time(LevelGenerator generator, String id, LevelGraph graph, int seeds) {
        long start = System.nanoTime();
        for (long seed = 0; seed < seeds; seed++) {
            try {
                if (graph == null) {
                    generator.generate(id, seed, null);
                } else {
                    GenerationJob job = generator.generateAsync(graph, seed, null, GraphRun.defaults());
                    job.finishNow();
                }
            } catch (LevelGenerationException e) {
                // a failed seed costs the same in both; counted in the time
            }
        }
        return System.nanoTime() - start;
    }
}
