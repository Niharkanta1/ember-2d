package dev.ember2d.kit.procgen;

import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * A generation in progress (F-040). {@link #work} runs steps for up to a time budget and returns, so a loading
 * screen can generate a little every frame and show {@link #progress}; the engine runs no threads of its own
 * (ARCHITECTURE.md, Threading), so this is how generation stays off the gameplay frames. A failed check starts the
 * next attempt with a derived seed.
 */
@PublicApi
public final class GenerationJob {

    private static final Log LOG = Log.get("procgen");

    private final Pipeline pipeline;
    private final LevelGenerator generator;
    private final long seed;
    private final GenContext context;
    private final List<Long> seeds = new ArrayList<>();
    private final long[] stepNanos;
    private int attempt;
    private int step;
    private long attemptSeed;
    private String lastReason;
    private GeneratedLevel result;
    private LevelGenerationException failure;
    private boolean cancelled;

    GenerationJob(LevelGenerator generator, Pipeline pipeline, long seed, GenParams params) {
        this.generator = generator;
        this.pipeline = pipeline;
        this.seed = seed;
        context = new GenContext(pipeline.width, pipeline.height, pipeline.kinds,
                params == null ? new GenParams() : params, pipeline.tileSize, pipeline.tiles, generator.assets());
        stepNanos = new long[pipeline.steps.length];
        context.registry = generator.steps();
        startAttempt();
    }

    /** The seed attempt n (from 0) runs with: the seed itself first, then seeds derived from it. */
    public static long attemptSeed(long seed, int attempt) {
        return attempt == 0 ? seed : new RandomXS(seed).split("attempt " + attempt).nextLong();
    }

    private void startAttempt() {
        attemptSeed = attemptSeed(seed, attempt);
        seeds.add(attemptSeed);
        context.reset();
        step = 0;
    }

    /**
     * Runs steps until done or about {@code millis} have passed (at least one step). Returns {@link #done}.
     */
    public boolean work(float millis) {
        long until = System.nanoTime() + (long) (millis * 1e6);
        while (!done()) {
            runStep();
            if (System.nanoTime() >= until) {
                break;
            }
        }
        return done();
    }

    /** Runs to the end. */
    public void finishNow() {
        while (!done()) {
            runStep();
        }
    }

    private void runStep() {
        int i = step;
        context.stepName = pipeline.stepNames[i];
        context.params = pipeline.params[i];
        context.rng = new RandomXS(attemptSeed).split(i + ":" + pipeline.stepNames[i]);
        long start = System.nanoTime();
        try {
            pipeline.steps[i].run(context);
            stepNanos[i] = System.nanoTime() - start;
            step++;
            if (step == pipeline.steps.length) {
                result = new GeneratedLevel(generator, pipeline, seed, attemptSeed, attempt + 1, context,
                        stepNanos.clone());
            }
        } catch (GenerationFailed e) {
            lastReason = e.getMessage();
            attempt++;
            if (attempt >= pipeline.attempts) {
                failure = new LevelGenerationException(pipeline.id, seeds, lastReason);
                LOG.warn(failure.getMessage());
            } else {
                LOG.debug(pipeline.id + ": attempt " + attempt + " failed (" + lastReason + "), retrying");
                startAttempt();
            }
        }
    }

    public boolean done() {
        return result != null || failure != null || cancelled;
    }

    /** About how far along, 0 to 1 (steps of the current attempt). */
    public float progress() {
        if (result != null) {
            return 1f;
        }
        return step / (float) pipeline.steps.length;
    }

    /** Stops; {@link #result} then throws. Safe at any time. */
    public void cancel() {
        cancelled = true;
    }

    /** Attempts so far (1 while the first runs). */
    public int attempts() {
        return result != null ? result.attempts() : attempt + 1;
    }

    /**
     * The level.
     *
     * @throws LevelGenerationException if every attempt failed
     * @throws IllegalStateException if not done or cancelled
     */
    public GeneratedLevel result() {
        if (failure != null) {
            throw failure;
        }
        if (result == null) {
            throw new IllegalStateException(cancelled ? "generation cancelled" : "generation not done");
        }
        return result;
    }
}
