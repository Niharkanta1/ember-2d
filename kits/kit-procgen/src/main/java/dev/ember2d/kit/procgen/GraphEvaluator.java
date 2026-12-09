package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.graph.GraphNode;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.NodeState;
import dev.ember2d.kit.procgen.graph.internal.GraphAccess;
import dev.ember2d.kit.procgen.graph.internal.MergeNode;
import dev.ember2d.kit.procgen.graph.internal.OutputNode;
import dev.ember2d.kit.procgen.graph.internal.ParamRefs;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs one attempt of a level graph node by node for a {@link GenerationJob} (F-072). A node works on its input's
 * state in place when it is that state's last user and on a copy otherwise, so a chain copies nothing; states are
 * pooled and reused across attempts.
 */
final class GraphEvaluator {

    final LevelGraph graph;
    final String[] ids;
    private final GraphNode[] order;
    private final int[][] inputs;
    private final int[] users;
    private final int[] remaining;
    private final JsonValue[] params;
    private final Step[] steps;
    private final boolean[] merge;
    private final boolean[] output;
    private final LevelState[] result;
    private final List<LevelState> all = new ArrayList<>();
    private final List<LevelState> pool = new ArrayList<>();
    private final boolean[] picked;
    private final Array<PlacedObjects.PlacedObject> kept;
    private final boolean keepStates;
    private final Map<String, NodeState> states;
    final long[] nanos;
    private int next;

    /** @param first a state to use first (the job's context state), so a chain allocates no state of its own */
    /** @param first a state to use first (the job's context state), so a chain allocates no state of its own */
    GraphEvaluator(LevelGraph graph, GenParams gen, GraphRun run, LevelState first) {
        this.graph = graph;
        all.add(first);
        GraphAccess.Bridge bridge = GraphAccess.get();
        Plan plan = (Plan) bridge.plan(graph);
        if (plan == null) {
            plan = new Plan(graph, bridge);
            bridge.plan(graph, plan);
        }
        int n = plan.ids.length;
        ids = plan.ids;
        order = plan.order;
        inputs = plan.inputs;
        users = plan.users;
        steps = plan.steps;
        merge = plan.merge;
        output = plan.output;
        remaining = new int[n];
        if (plan.anyReferences || !graph.params().isEmpty()) {
            ObjectMap<String, JsonValue> values = bridge.values(graph, gen);   // throws for bad values, before any node
            params = new JsonValue[n];
            for (int i = 0; i < n; i++) {
                params[i] = plan.references[i] ? ParamRefs.resolve(plan.params[i],
                        name -> ParamRefs.copy(values.get(name))) : plan.params[i];
            }
        } else {
            params = plan.params;   // nothing to resolve or check: the plan's (read-only) parameters
        }
        result = new LevelState[n];
        picked = plan.anyMerge ? new boolean[graph.width() * graph.height()] : null;   // merge scratch when needed
        kept = plan.anyMerge ? new Array<>() : null;
        keepStates = run != null && bridge.keepStates(run);
        states = keepStates ? new HashMap<>() : null;
        nanos = new long[n];
    }

    /** What a graph's evaluation needs that does not change between runs; built once per parsed graph. */
    private static final class Plan {
        final String[] ids;
        final GraphNode[] order;
        final int[][] inputs;   // indices into order; [in] or [a, b]
        final int[] users;
        final JsonValue[] params;   // references unresolved
        final boolean[] references;
        final Step[] steps;
        final boolean[] merge;
        final boolean[] output;
        final boolean anyMerge;
        final boolean anyReferences;

        Plan(LevelGraph graph, GraphAccess.Bridge bridge) {
            List<String> runOrder = graph.runOrder();
            int n = runOrder.size();
            ids = runOrder.toArray(new String[0]);
            order = new GraphNode[n];
            Map<String, Integer> position = new HashMap<>();
            for (int i = 0; i < n; i++) {
                order[i] = graph.node(ids[i]);
                position.put(ids[i], i);
            }
            inputs = new int[n][];
            users = new int[n];
            for (int i = 0; i < n; i++) {
                List<String> in = order[i].inputs();
                inputs[i] = new int[in.size()];
                for (int k = 0; k < in.size(); k++) {
                    inputs[i][k] = position.get(in.get(k));
                    users[inputs[i][k]]++;
                }
            }
            params = new JsonValue[n];
            references = new boolean[n];
            steps = new Step[n];
            merge = new boolean[n];
            output = new boolean[n];
            boolean any = false;
            boolean refs = false;
            for (int i = 0; i < n; i++) {
                params[i] = bridge.stepParams(order[i]);
                references[i] = bridge.hasReferences(order[i]);
                steps[i] = bridge.step(order[i]);
                merge[i] = MergeNode.TYPE.equals(order[i].type());
                output[i] = OutputNode.TYPE.equals(order[i].type());
                any |= merge[i];
                refs |= references[i];
            }
            anyMerge = any;
            anyReferences = refs;
        }
    }

    int nodeCount() {
        return order.length;
    }

    /** Nodes run so far in this attempt. */
    int position() {
        return next;
    }

    String nextId() {
        return ids[next];
    }

    void startAttempt() {
        pool.clear();
        for (int i = 0; i < all.size(); i++) {   // no addAll: it copies through a new array every attempt
            pool.add(all.get(i));
        }
        Arrays.fill(result, null);
        System.arraycopy(users, 0, remaining, 0, users.length);
        Arrays.fill(nanos, 0L);
        if (states != null) {
            states.clear();
        }
        next = 0;
    }

    private LevelState take() {
        if (pool.isEmpty()) {
            LevelState s = new LevelState(graph.width(), graph.height());
            all.add(s);
            return s;
        }
        return pool.remove(pool.size() - 1);
    }

    /** The input's state: taken over by its last user, copied for the others. */
    private LevelState acquire(int input) {
        remaining[input]--;
        LevelState src = result[input];
        if (remaining[input] == 0) {
            result[input] = null;
            return src;
        }
        LevelState copy = take();
        copy.copyFrom(src);
        return copy;
    }

    /**
     * Runs the next node. Returns the level state when it was the output node, else null.
     *
     * @throws GenerationFailed when the node rejects the attempt
     */
    LevelState runNext(GenContext c, long attemptSeed) {
        int i = next;
        GraphNode node = order[i];
        int[] in = inputs[i];
        if (output[i]) {   // hands its input over: no work, no clock reads (slow on some devices), IDs already set
            LevelState own = acquire(in[0]);
            result[i] = own;
            if (keepStates) {
                keep(node, own, 0L);
            }
            next++;
            return own;
        }
        long start = System.nanoTime();
        LevelState own;
        if (in.length == 0) {
            own = take();
            own.clear();
        } else {
            own = acquire(in[0]);
        }
        LevelState b = null;
        if (merge[i]) {
            int bi = in[1];
            remaining[bi]--;
            b = result[bi];
        }
        if (node.enabled()) {
            if (merge[i]) {
                MergeNode.apply(params[i], graph.kinds(), own.grid, own.layers, own.objects, own.shared, b.grid,
                        b.layers, b.objects, b.shared, picked, kept);
            } else {
                c.state = own;
                c.stepName = node.id();
                c.params = params[i];
                c.rng = new RandomXS(attemptSeed).split(node.id());
                steps[i].run(c);
            }
        }
        if (merge[i] && remaining[in[1]] == 0) {
            pool.add(result[in[1]]);
            result[in[1]] = null;
        }
        own.objects.assignGenIds(node.id());
        nanos[i] = System.nanoTime() - start;
        result[i] = own;
        if (keepStates) {
            keep(node, own, nanos[i]);
        }
        next++;
        return null;
    }

    /** Keeps a copy of a node's result for tools ({@link GraphRun#keepStates()}). */
    private void keep(GraphNode node, LevelState own, long nodeNanos) {
        IntGrid grid = new IntGrid(graph.width(), graph.height());
        grid.copyFrom(own.grid);
        TileLayers layers = new TileLayers(graph.width(), graph.height());
        layers.copyFrom(own.layers);
        PlacedObjects objects = new PlacedObjects();
        objects.copyFrom(own.objects);
        states.put(node.id(), GraphAccess.get().nodeState(grid, layers, objects, nodeNanos,
                GeneratedLevel.checksum(own.grid, own.layers, own.objects)));
    }

    NodeState nodeState(String id) {
        return states == null ? null : states.get(id);
    }
}
