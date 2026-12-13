package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.internal.SubgraphNode;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelSnapshot;
import dev.ember2d.kit.procgen.state.LevelState;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Generates levels from pipelines (F-040) and level graphs (F-072): JSON assets read once and kept (parsed again after
 * a hot reload), run with a seed. The same pipeline or graph, seed and parameters give the same level on every
 * platform. A graph file has {@code "nodes"}, a pipeline {@code "steps"}; both kinds of ID work everywhere.
 */
@PublicApi
public final class LevelGenerator {

    private static final Log LOG = Log.get("procgen");

    private final Assets assets;
    private final StepRegistry steps;
    private final ObjectMap<String, Pipeline> pipelines = new ObjectMap<>();
    private final ObjectMap<String, LevelGraph> graphs = new ObjectMap<>();
    private int generation;

    public LevelGenerator(Assets assets, StepRegistry steps) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.steps = Objects.requireNonNull(steps, "steps");
        generation = assets.generation();
    }

    public Assets assets() {
        return assets;
    }

    public StepRegistry steps() {
        return steps;
    }

    /**
     * A pipeline by asset ID.
     *
     * @throws ProcgenDataException for an unknown ID or invalid data
     */
    public Pipeline pipeline(String id) {
        checkReload();
        Pipeline p = pipelines.get(id);
        if (p == null) {
            if (!assets.contains(id)) {
                throw new ProcgenDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id
                        + "\""));
            }
            p = Pipeline.parse(assets.get(id, JsonValue.class), id, assets.path(id), steps);
            checkSubgraphs(id, assets.get(id, JsonValue.class));
            pipelines.put(id, p);
        }
        return p;
    }

    /**
     * A level graph by asset ID (F-072), parsed once and kept; parsed again after a hot reload, keeping the previous
     * graph (and logging the problems) when the new file is invalid.
     *
     * @throws ProcgenDataException for an unknown ID or invalid data
     */
    public LevelGraph graph(String id) {
        checkReload();
        LevelGraph g = graphs.get(id);
        if (g == null) {
            if (!assets.contains(id)) {
                throw new ProcgenDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id
                        + "\""));
            }
            g = LevelGraph.parse(assets.get(id, JsonValue.class), id, assets.path(id), steps);
            checkSubgraphs(id, assets.get(id, JsonValue.class));
            graphs.put(id, g);
        }
        return g;
    }

    /**
     * Rejects {@code subgraph} chains that come back to a graph already in them, or that are deeper than
     * {@link SubgraphNode#MAX_DEPTH} (F-078), naming the node and the chain of graphs.
     */
    private void checkSubgraphs(String id, JsonValue json) {
        List<String> problems = new ArrayList<>();
        List<String> chain = new ArrayList<>();
        chain.add(id);
        walkSubgraphs(json, chain, problems);
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(assets.path(id), problems);
        }
    }

    private void walkSubgraphs(JsonValue json, List<String> chain, List<String> problems) {
        JsonValue list = json == null ? null : json.has("nodes") ? json.get("nodes") : json.get("steps");
        for (JsonValue n = list == null ? null : list.child; n != null; n = n.next) {
            String type = n.getString("type", n.getString("step", null));
            String sub = n.getString("graph", null);
            if (!SubgraphNode.TYPE.equals(type) || sub == null || !n.getBoolean("enabled", true)) {
                continue;
            }
            List<String> next = new ArrayList<>(chain);
            next.add(sub);
            String where = chain.get(chain.size() - 1) + " node \"" + n.getString("id", type) + "\": ";
            if (chain.contains(sub)) {
                problems.add(where + "the graphs inside each other make a cycle: " + String.join(" -> ", next));
            } else if (next.size() - 1 > SubgraphNode.MAX_DEPTH) {
                problems.add(where + "subgraphs nested deeper than " + SubgraphNode.MAX_DEPTH + ": "
                        + String.join(" -> ", next));
            } else if (!assets.contains(sub)) {
                problems.add(where + "the manifest has no JSON asset \"" + sub + "\" (a level graph)");
            } else {
                JsonValue sj = assets.get(sub, JsonValue.class);
                if (sj == null || !sj.isObject() || !sj.has("nodes")) {
                    problems.add(where + "\"" + sub + "\" is not a level graph (it has no \"nodes\")");
                } else {
                    walkSubgraphs(sj, next, problems);
                }
            }
        }
    }

    /** Whether an asset ID names a level graph (its JSON has {@code "nodes"}) rather than a pipeline. */
    private boolean isGraph(String id) {
        if (graphs.containsKey(id)) {
            return true;
        }
        if (pipelines.containsKey(id) || !assets.contains(id)) {
            return false;
        }
        JsonValue json = assets.get(id, JsonValue.class);
        return json != null && json.isObject() && json.has("nodes");
    }

    private void checkReload() {
        if (assets.generation() == generation) {
            return;
        }
        generation = assets.generation();
        for (ObjectMap.Entry<String, LevelGraph> e : new ObjectMap<>(graphs).entries()) {
            try {
                graphs.put(e.key, LevelGraph.parse(assets.get(e.key, JsonValue.class), e.key, assets.path(e.key),
                        steps));
            } catch (ProcgenDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous graph)");
            }
        }
        for (ObjectMap.Entry<String, Pipeline> e : new ObjectMap<>(pipelines).entries()) {
            try {
                pipelines.put(e.key, Pipeline.parse(assets.get(e.key, JsonValue.class), e.key, assets.path(e.key),
                        steps));
            } catch (ProcgenDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous pipeline)");
            }
        }
    }

    /**
     * Generates a level now (blocking) from a pipeline or graph ID.
     *
     * @throws LevelGenerationException if every attempt failed its checks
     */
    public GeneratedLevel generate(String pipelineId, long seed, GenParams params) {
        GenerationJob job = generateAsync(pipelineId, seed, params);
        job.finishNow();
        return job.result();
    }

    /**
     * Starts a generation from a pipeline or graph ID that runs a little at a time ({@link GenerationJob#work}), for
     * loading screens.
     * In a dev run started by the editor's "Play this seed", the first generation of the requested ID uses the
     * editor's seed and values ({@link DevLevel}).
     *
     * @throws ProcgenDataException for invalid data or, for a graph, a parameter value of the wrong type or range
     */
    public GenerationJob generateAsync(String pipelineId, long seed, GenParams params) {
        checkReload();
        DevLevel dev = DevLevel.take(pipelineId);   // the editor's Play this seed (F-075), once
        if (dev != null) {
            seed = dev.seed();
            params = dev.params(params);
        }
        if (isGraph(pipelineId)) {
            return new GenerationJob(this, graph(pipelineId), seed, params, GraphRun.defaults());
        }
        return new GenerationJob(this, pipeline(pipelineId), seed, params);
    }

    /**
     * Starts a generation of a parsed graph, for example an unsaved one in a tool (F-072).
     *
     * @param run tool options ({@link GraphRun#keepStates()}, attempts), or {@link GraphRun#defaults()}
     * @throws ProcgenDataException for a parameter value of the wrong type or range
     */
    public GenerationJob generateAsync(LevelGraph graph, long seed, GenParams params, GraphRun run) {
        return new GenerationJob(this, graph, seed, params, run == null ? GraphRun.defaults() : run);
    }

    /**
     * Brings a saved generated level back (F-073): regenerates only the attempt that succeeded, compares its checksum
     * with the saved fingerprint and applies the changes made in play. When the game's generator data changed since
     * the save, the saved snapshot is used if there is one; otherwise a fresh level of the same seed and parameters is
     * returned with the changes not applied ({@link LevelRestore.Outcome#DATA_CHANGED}).
     *
     * @throws ProcgenDataException for an unknown source ID or a saved parameter value that is no longer valid
     * @throws LevelGenerationException when the data changed, there is no snapshot, and the saved seed no longer gives
     *     a level at all
     */
    public LevelRestore restore(LevelState state) {
        Objects.requireNonNull(state, "state");
        String id = state.source();
        GenParams params = state.params();
        GeneratedLevel again = null;
        String why;
        try {
            GenerationJob job = generateAsync(id, state.attemptSeed(), params).limitAttempts(1);
            job.finishNow();
            again = job.result();
            why = "its checksum is " + Checksum.hex(again.checksum()) + ", the save has "
                    + Checksum.hex(state.fingerprint());
        } catch (LevelGenerationException e) {
            why = "the saved attempt fails now: " + e.reason();
        }
        String seed = Checksum.hex(state.seed());
        int changes = state.changes().size();
        if (again != null && again.checksum() == state.fingerprint()) {
            GeneratedLevel level = new GeneratedLevel(again, state.seed(), state.attemptSeed(), 1);
            state.changes().applyTo(level);
            return new LevelRestore(level, LevelRestore.Outcome.EXACT, id + " seed " + seed + " restored with "
                    + changes + " change(s)");
        }
        if (state.hasSnapshot()) {
            LevelSnapshot s = state.snapshot();
            WorkState ws = new WorkState(s.width(), s.height());
            ws.grid.copyFrom(s.grid());
            ws.layers.copyFrom(s.layers());
            ws.objects.copyFrom(s.objects());
            GeneratedLevel level = new GeneratedLevel(this, id, s.width(), s.height(), s.tileSize(), s.tiles(),
                    new CellKinds(s.kinds()), new String[0], state.seed(), state.attemptSeed(), 1, ws, new long[0]);
            state.changes().applyTo(level);
            String message = id + " seed " + seed + " restored from its snapshot with " + changes
                    + " change(s): the generator data changed since the save (" + why + ")";
            LOG.info(message);
            return new LevelRestore(level, LevelRestore.Outcome.SNAPSHOT, message);
        }
        GeneratedLevel fresh = generate(id, state.seed(), params);
        String message = id + " seed " + seed + ": the generator data changed since the save (" + why
                + ") and the save has no snapshot; a new level from the same seed, " + changes
                + " saved change(s) not applied";
        LOG.warn(message);
        return new LevelRestore(fresh, LevelRestore.Outcome.DATA_CHANGED, message);
    }
}
