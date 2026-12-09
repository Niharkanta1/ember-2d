package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * What one step or graph node works on (F-072): the grid with its marks and regions, the painted layers, the placed
 * objects and the values steps share. A pipeline has one; a graph has one per node result (shared along a chain,
 * copied at branches).
 */
final class LevelState {

    final IntGrid grid;
    final TileLayers layers;
    final PlacedObjects objects = new PlacedObjects();
    final ObjectMap<String, Object> shared = new ObjectMap<>();

    LevelState(int width, int height) {
        grid = new IntGrid(width, height);
        layers = new TileLayers(width, height);
    }

    /** An empty level: every cell the first kind, no marks, regions, layers, objects or shared values. */
    void clear() {
        grid.clear();
        layers.clear();
        objects.clear();
        shared.clear();
    }

    /** A copy of another state; shared values are copied by reference. */
    void copyFrom(LevelState other) {
        grid.copyFrom(other.grid);
        layers.copyFrom(other.layers);
        objects.copyFrom(other.objects);
        shared.clear();
        shared.putAll(other.shared);
    }
}
