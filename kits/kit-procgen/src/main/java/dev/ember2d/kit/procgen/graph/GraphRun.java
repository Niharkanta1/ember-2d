package dev.ember2d.kit.procgen.graph;

import dev.ember2d.core.PublicApi;

/** Options for running a graph from tools (F-072); games use {@link #defaults()}. */
@PublicApi
public final class GraphRun {

    boolean keepStates;
    int attempts;

    private GraphRun() {
    }

    /** No node states kept; the graph's own attempts. */
    public static GraphRun defaults() {
        return new GraphRun();
    }

    /** Keeps a copy of every node's result ({@code GenerationJob.nodeState}). Returns this. */
    public GraphRun keepStates() {
        keepStates = true;
        return this;
    }

    /**
     * Overrides the graph's attempts (1 = this seed only). Returns this.
     *
     * @throws IllegalArgumentException below 1
     */
    public GraphRun attempts(int attempts) {
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts must be at least 1 (was " + attempts + ")");
        }
        this.attempts = attempts;
        return this;
    }
}
