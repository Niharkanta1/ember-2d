package dev.ember2d.kit.procgen.graph.internal;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.graph.GraphNode;
import dev.ember2d.kit.procgen.graph.GraphRun;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.NodeState;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * Kit-internal access to level graph data that is not public API (F-072): the root package's generator runs graphs
 * through it. Set by {@link LevelGraph} when its class is initialised, which happens before any graph exists.
 */
public final class GraphAccess {

    /** What the generator needs from the graph package. */
    public interface Bridge {
        Step step(GraphNode node);

        /** The step's parameter object ({@code "step"} first), references unresolved. */
        JsonValue stepParams(GraphNode node);

        /** Whether the node's parameters contain {@code $} references. */
        boolean hasReferences(GraphNode node);

        /** The node's position in the file. */
        int index(GraphNode node);

        String file(LevelGraph graph);

        boolean keepStates(GraphRun run);

        /** The attempts override, or 0. */
        int attempts(GraphRun run);

        NodeState nodeState(IntGrid grid, TileLayers layers, PlacedObjects objects, long nanos, long checksum);

        /**
         * The value of every declared parameter for a run, plus {@code depth} and {@code difficulty}.
         *
         * @throws dev.ember2d.kit.procgen.ProcgenDataException naming the graph file and parameter for a value that
         *     does not parse as its type or lies outside its min and max
         */
        ObjectMap<String, JsonValue> values(LevelGraph graph, GenParams params);

        /** The generator's evaluation plan cached on a graph (graphs are immutable), or null. */
        Object plan(LevelGraph graph);

        void plan(LevelGraph graph, Object plan);
    }

    private static Bridge bridge;

    private GraphAccess() {
    }

    public static void set(Bridge b) {
        bridge = b;
    }

    public static Bridge get() {
        if (bridge == null) {
            throw new IllegalStateException("LevelGraph not initialised");
        }
        return bridge;
    }
}
