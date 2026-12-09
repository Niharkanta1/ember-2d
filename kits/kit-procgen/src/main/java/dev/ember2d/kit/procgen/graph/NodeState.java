package dev.ember2d.kit.procgen.graph;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * A read-only copy of one node's result (F-072), kept by a job started with {@link GraphRun#keepStates()}: for the
 * editor's per-node preview and the dev tools' Level panel.
 */
@PublicApi
public final class NodeState {

    private final IntGrid grid;
    private final TileLayers layers;
    private final PlacedObjects objects;
    private final long nanos;
    private final long checksum;

    NodeState(IntGrid grid, TileLayers layers, PlacedObjects objects, long nanos, long checksum) {
        this.grid = grid;
        this.layers = layers;
        this.objects = objects;
        this.nanos = nanos;
        this.checksum = checksum;
    }

    /** The grid with its marks and regions (a copy: changing it changes nothing else). */
    public IntGrid grid() {
        return grid;
    }

    public TileLayers layers() {
        return layers;
    }

    public PlacedObjects objects() {
        return objects;
    }

    /** The node's run time in the attempt that produced the level (0 when bypassed). */
    public long nanos() {
        return nanos;
    }

    /** The node's result checksum, computed as {@code GeneratedLevel.checksum()}. */
    public long checksum() {
        return checksum;
    }
}
