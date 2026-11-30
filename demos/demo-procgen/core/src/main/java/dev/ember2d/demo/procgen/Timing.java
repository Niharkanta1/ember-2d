package dev.ember2d.demo.procgen;

import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import java.util.Locale;

/**
 * Generation timings (F-040, I-1270): each pipeline over consecutive seeds, every attempt counted (failed checks
 * included), the data work only (no map building). The demo's "Time" button and the seed sweep use it.
 */
final class Timing {

    private Timing() {
    }

    /** One line per pipeline: seeds, mean and worst milliseconds, attempts a level, failures. */
    static String run(LevelGenerator generator, int seeds) {
        StringBuilder out = new StringBuilder();
        for (String pipeline : Levels.PIPELINES) {
            long total = 0;
            long worst = 0;
            int attempts = 0;
            int failed = 0;
            for (long seed = 0; seed < seeds; seed++) {
                long start = System.nanoTime();
                try {
                    GeneratedLevel level = generator.generate(pipeline, seed, null);
                    attempts += level.attempts();
                } catch (LevelGenerationException e) {
                    failed++;
                }
                long took = System.nanoTime() - start;
                total += took;
                worst = Math.max(worst, took);
            }
            out.append(String.format(Locale.ROOT, "%s: %d seeds, mean %.1f ms, worst %.1f ms, %.2f attempts, %d failed%n",
                    pipeline, seeds, total / 1e6 / seeds, worst / 1e6, attempts / (double) Math.max(1, seeds - failed),
                    failed));
        }
        return out.toString();
    }
}
