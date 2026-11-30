package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.core.PublicApi;

/**
 * The behaviour tree an agent runs (F-038, component), ticked every fixed step by the {@link BehaviourSystem}.
 * Utility AI and schedules set {@link #tree}; a prefab can too. Changing it aborts the running tree and starts the
 * new one at its root on the next tick. With {@link #loop} the tree starts again when it ends; without, the agent
 * waits with {@link #lastStatus()} until {@link #tree} changes or {@link #restart()} is called.
 */
@PublicApi
public final class Behaviour {

    /** The tree's asset ID, for example {@code "ai/patrol"}; null runs nothing. */
    public String tree;
    public boolean loop = true;

    // runtime (BehaviourSystem)
    BehaviourTree bound;
    String boundId;
    int[] ints = new int[0];
    float[] floats = new float[0];
    float clock;
    RandomXS128 random;
    Status last;
    boolean done;
    boolean restartRequested;

    /** How the tree last ended, or null while it has not ended yet. */
    public Status lastStatus() {
        return last;
    }

    /** True once a tree without {@link #loop} has ended. */
    public boolean isDone() {
        return done;
    }

    /** Runs the tree again from its root on the next tick (aborting it if it is running). */
    public void restart() {
        restartRequested = true;
    }

    /** The tree the agent is running (its definition), or null. */
    public BehaviourTree running() {
        return bound;
    }

    /**
     * Appends the path of running nodes from the root, "sequence > repeat > selector > action shoot", or nothing while
     * no tree runs. For the debugger; allocation-free.
     */
    public void describeRunning(StringBuilder out) {
        if (bound == null || ints.length == 0) {
            return;
        }
        int node = 0;
        boolean first = true;
        while (node >= 0 && ints[bound.runSlot[node]] != 0) {
            if (!first) {
                out.append(" > ");
            }
            first = false;
            String name = bound.names[node];
            out.append(BehaviourTree.kind(bound.type[node]));
            if (name != null) {
                out.append(' ').append(name);
            }
            int next = -1;
            for (int child : bound.children[node]) {
                if (child != node && ints[bound.runSlot[child]] != 0) {
                    next = child;
                    break;
                }
            }
            node = next;
        }
    }
}
