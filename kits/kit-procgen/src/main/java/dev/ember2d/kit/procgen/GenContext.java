package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * What a step sees (F-040): the grid, the cell kinds, its own random numbers (from the seed, the attempt and its
 * place in the pipeline), its parameters, the game's {@link GenParams}, the painted layers, the placed objects, and
 * values steps share (for example the room graph).
 */
@PublicApi
public final class GenContext {

    /** The level the running step works on: the context's own for pipelines, each node's for graphs (F-072). */
    WorkState state;
    final CellKinds kinds;
    final GenParams gen;
    final int tileSize;
    final String tiles;
    final dev.ember2d.assets.Assets assets;
    StepRegistry registry;
    RandomXS rng;
    JsonValue params;
    String stepName;

    GenContext(int width, int height, CellKinds kinds, GenParams gen, int tileSize, String tiles,
            dev.ember2d.assets.Assets assets) {
        this.assets = assets;
        state = new WorkState(width, height);
        this.kinds = kinds;
        this.gen = gen;
        this.tileSize = tileSize;
        this.tiles = tiles;
    }

    public IntGrid grid() {
        return state.grid;
    }

    public CellKinds kinds() {
        return kinds;
    }

    /** This step's random numbers. */
    public RandomXS rng() {
        return rng;
    }

    /** This step's JSON object (its parameters next to {@code "step"}). */
    public JsonValue params() {
        return params;
    }

    public GenParams gen() {
        return gen;
    }

    public TileLayers layers() {
        return state.layers;
    }

    public PlacedObjects objects() {
        return state.objects;
    }

    /** Tile size in pixels. */
    public int tileSize() {
        return tileSize;
    }

    /** The tile source map's asset ID (the pipeline's {@code "tiles"}), or null. */
    public String tiles() {
        return tiles;
    }

    /** The assets, for data a step reads (tilesets, tables, room maps). */
    public dev.ember2d.assets.Assets assets() {
        return assets;
    }

    /**
     * A reachability by name (the {@code "reach"} parameter of checks and placement).
     *
     * @throws IllegalArgumentException for an unknown name
     */
    public dev.ember2d.kit.procgen.check.Reachability reachability(String name) {
        dev.ember2d.kit.procgen.check.Reachability r = registry == null ? null : registry.reach(name);
        if (r == null) {
            throw new IllegalArgumentException(stepName + ": unknown reachability \"" + name + "\"; known: "
                    + (registry == null ? "[]" : registry.reachNames()));
        }
        return r;
    }

    /** The running step's name (a graph node's ID in level graphs, F-072). */
    /** The steps this generation runs with (F-077: generated rooms run their room graphs with the same steps). */
    public StepRegistry steps() {
        return registry;
    }

    public String stepName() {
        return stepName;
    }

    /** A value an earlier step shared (for example {@code "rooms"}), or null. */
    @SuppressWarnings("unchecked")
    public <T> T shared(String key) {
        return (T) state.shared.get(key);
    }

    public void share(String key, Object value) {
        state.shared.put(key, value);
    }

    /** A kind's id by the name in a parameter, or the default name. */
    public int kind(String param, String defaultName) {
        return kinds.id(params.getString(param, defaultName));
    }

    /**
     * Rejects this attempt.
     *
     * @throws GenerationFailed always
     */
    public GenerationFailed fail(String reason) {
        throw new GenerationFailed(stepName + ": " + reason);
    }

    void reset() {
        state.clear();
    }
}
