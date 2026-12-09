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
    private final int[][] inputs;   // indices into order; [in] or [a, b]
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
    private final Array<PlacedObjects.PlacedObject> kept = new Array<>();
    private final boolean keepStates;
    private final Map<String, NodeState> states = new HashMap<>();
    final long[] nanos;
    private int next;

    GraphEvaluator(LevelGraph graph, GenParams gen, GraphRun run) {
        this.graph = graph;
        GraphAccess.Bridge bridge = GraphAccess.get();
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
        remaining = new int[n];
        ObjectMap<String, JsonValue> values = bridge.values(graph, gen);   // throws for bad values, before any node
        params = new JsonValue[n];
        steps = new Step[n];
        merge = new boolean[n];
        output = new boolean[n];
        for (int i = 0; i < n; i++) {
            JsonValue p = bridge.stepParams(order[i]);
            params[i] = bridge.hasReferences(order[i]) ? ParamRefs.resolve(p, name -> ParamRefs.copy(values.get(name)))
                    : p;
            steps[i] = bridge.step(order[i]);
            merge[i] = MergeNode.TYPE.equals(order[i].type());
            output[i] = OutputNode.TYPE.equals(order[i].type());
        }
        result = new LevelState[n];
        picked = new boolean[graph.width() * graph.height()];
        keepStates = run != null && bridge.keepStates(run);
        nanos = new long[n];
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
        pool.addAll(all);
        Arrays.fill(result, null);
        System.arraycopy(users, 0, remaining, 0, users.length);
        Arrays.fill(nanos, 0L);
        states.clear();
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
        if (node.enabled() && !output[i]) {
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
            IntGrid grid = new IntGrid(graph.width(), graph.height());
            grid.copyFrom(own.grid);
            TileLayers layers = new TileLayers(graph.width(), graph.height());
            layers.copyFrom(own.layers);
            PlacedObjects objects = new PlacedObjects();
            objects.copyFrom(own.objects);
            states.put(node.id(), GraphAccess.get().nodeState(grid, layers, objects, nanos[i],
                    GeneratedLevel.checksum(own.grid, own.layers, own.objects)));
        }
        next++;
        return output[i] ? own : null;
    }

    NodeState nodeState(String id) {
        return states.get(id);
    }
}
