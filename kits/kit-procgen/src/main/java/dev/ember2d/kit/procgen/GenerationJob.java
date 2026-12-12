package dev.ember2d.kit.procgen;

import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.NodeState;
import dev.ember2d.kit.procgen.graph.internal.GraphAccess;
import java.util.ArrayList;
import java.util.List;

/**
 * A generation in progress (F-040). {@link #work} runs steps for up to a time budget and returns, so a loading
 * screen can generate a little every frame and show {@link #progress}; the engine runs no threads of its own
 * (ARCHITECTURE.md, Threading), so this is how generation stays off the gameplay frames. A failed check starts the
 * next attempt with a derived seed. Runs pipelines step by step and level graphs node by node (F-072).
 */
@PublicApi
public final class GenerationJob {

    private static final Log LOG = Log.get("procgen");

    private final Pipeline pipeline;           // null for a graph
    private final GraphEvaluator graph;        // null for a pipeline
    private final String sourceId;
    private int maxAttempts;
    private final LevelGenerator generator;
    private final long seed;
    private final GenContext context;
    private final List<Long> seeds = new ArrayList<>();
    private final long[] stepNanos;
    private int attempt;
    private int step;
    private long attemptSeed;
    private String lastReason;
    private String failedNode;
    private GeneratedLevel result;
    private LevelGenerationException failure;
    private boolean cancelled;

    GenerationJob(LevelGenerator generator, Pipeline pipeline, long seed, GenParams params) {
        this.generator = generator;
        this.pipeline = pipeline;
        this.graph = null;
        this.sourceId = pipeline.id;
        this.maxAttempts = pipeline.attempts;
        this.seed = seed;
        context = new GenContext(pipeline.width, pipeline.height, pipeline.kinds,
                params == null ? new GenParams() : params, pipeline.tileSize, pipeline.tiles, generator.assets());
        stepNanos = new long[pipeline.steps.length];
        context.registry = generator.steps();
        startAttempt();
    }

    /**
     * A level graph job (F-072).
     *
     * @throws ProcgenDataException for a parameter value that does not parse as its type or lies outside its range
     */
    GenerationJob(LevelGenerator generator, LevelGraph graph, long seed, GenParams params, GraphRun run) {
        GenParams gen = params == null ? new GenParams() : params;
        this.generator = generator;
        this.pipeline = null;
        context = new GenContext(graph.width(), graph.height(), graph.kinds(), gen, graph.tileSize(), graph.tiles(),
                generator.assets());
        this.graph = new GraphEvaluator(graph, gen, run, context.state);
        this.sourceId = graph.id();
        int override = run == null ? 0 : GraphAccess.get().attempts(run);
        this.maxAttempts = override > 0 ? override : graph.attempts();
        this.seed = seed;
        stepNanos = this.graph.nanos;
        context.registry = generator.steps();
        startAttempt();
    }

    /** Limits the attempts (a restore runs only the attempt that succeeded, F-073). */
    GenerationJob limitAttempts(int attempts) {
        maxAttempts = Math.max(1, attempts);
        return this;
    }

    /** The seed attempt n (from 0) runs with: the seed itself first, then seeds derived from it. */
    public static long attemptSeed(long seed, int attempt) {
        return attempt == 0 ? seed : new RandomXS(seed).split("attempt " + attempt).nextLong();
    }

    private void startAttempt() {
        attemptSeed = attemptSeed(seed, attempt);
        seeds.add(attemptSeed);
        if (graph != null) {
            graph.startAttempt();
        } else {
            context.reset();
        }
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
        if (graph != null) {
            runNode();
            return;
        }
        int i = step;
        String salt = i + ":" + pipeline.stepNames[i];   // also the node ID of a converted pipeline (F-072)
        context.stepName = pipeline.stepNames[i];
        context.params = pipeline.params[i];
        context.rng = new RandomXS(attemptSeed).split(salt);
        long start = System.nanoTime();
        try {
            pipeline.steps[i].run(context);
            context.state.objects.assignGenIds(salt);
            stepNanos[i] = System.nanoTime() - start;
            step++;
            if (step == pipeline.steps.length) {
                result = new GeneratedLevel(generator, pipeline, seed, attemptSeed, attempt + 1, context,
                        stepNanos.clone());
            }
        } catch (GenerationFailed e) {
            failed(e, salt);
        }
    }

    private void runNode() {
        String id = graph.nextId();
        try {
            WorkState level = graph.runNext(context, attemptSeed);
            step++;
            if (level != null) {
                result = new GeneratedLevel(generator, sourceId, graph.graph.width(), graph.graph.height(),
                        graph.graph.tileSize(), graph.graph.tiles(), graph.graph.kinds(), graph.ids, seed,
                        attemptSeed, attempt + 1, level, stepNanos.clone());
            }
        } catch (GenerationFailed e) {
            failed(e, id);
        }
    }

    private void failed(GenerationFailed e, String node) {
        lastReason = e.getMessage();
        failedNode = node;
        attempt++;
        if (attempt >= maxAttempts) {
            failure = new LevelGenerationException(sourceId, seeds, lastReason);
            LOG.warn(failure.getMessage());
        } else {
            LOG.debug(sourceId + ": attempt " + attempt + " failed (" + lastReason + "), retrying");
            startAttempt();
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
        return step / (float) (graph != null ? graph.nodeCount() : pipeline.steps.length);
    }

    /** Stops; {@link #result} then throws. Safe at any time. */
    public void cancel() {
        cancelled = true;
    }

    /**
     * A copy of a graph node's result in the current (or successful) attempt, for tools (F-072): kept only by jobs
     * started with {@link GraphRun#keepStates()}; null otherwise, for a node that has not run, and for pipelines.
     */
    public NodeState nodeState(String nodeId) {
        return graph == null ? null : graph.nodeState(nodeId);
    }

    /**
     * The node (a graph node's ID, or a pipeline's {@code "<index>:<step>"}) that failed the last failed attempt, or
     * null when none failed.
     */
    public String failedNode() {
        return failedNode;
    }

    /**
     * The graph node the next {@link #work} runs: after a step threw an exception (not a failed check), the node that
     * threw (F-075: the editor marks it). Null when done and for pipelines.
     */
    public String currentNode() {
        return graph == null || done() ? null : graph.nextId();
    }

    /** The reason the last failed attempt gave, or null when none failed. */
    public String lastReason() {
        return lastReason;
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
