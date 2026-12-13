package dev.ember2d.kit.procgen;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.build.TmxWriter;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.TileMap;

/**
 * A generated level (F-040): the grid, its marks and regions, the painted layers and placed objects, the seed and how
 * many attempts it took. {@link #finish} builds the map on the render thread; then {@link #map()} is an ordinary
 * {@link TileMap} for rendering, collision, {@code MapSpawner}, occluders, vision and AI.
 */
@PublicApi
public final class GeneratedLevel implements Disposable {

    private final LevelGenerator generator;
    private final String sourceId;
    private final int width;
    private final int height;
    private final int tileSize;
    private final String tiles;
    private final CellKinds kinds;
    private final String[] stepNames;
    private final long seed;
    private final long attemptSeed;
    private final int attempts;
    private final IntGrid grid;
    private final TileLayers layers;
    private final PlacedObjects objects;
    private final com.badlogic.gdx.utils.ObjectMap<String, Object> shared;
    private final long[] stepNanos;
    private TiledMap tiled;
    private TileMap map;
    private float tileUnits = 1f;

    GeneratedLevel(LevelGenerator generator, Pipeline pipeline, long seed, long attemptSeed, int attempts,
            GenContext c, long[] stepNanos) {
        this(generator, pipeline.id, pipeline.width, pipeline.height, pipeline.tileSize, pipeline.tiles,
                pipeline.kinds, pipeline.stepNames, seed, attemptSeed, attempts, c.state, stepNanos);
    }

    /** A level from a pipeline or a level graph (F-072): step names are a graph's node IDs in run order. */
    GeneratedLevel(LevelGenerator generator, String sourceId, int width, int height, int tileSize, String tiles,
            CellKinds kinds, String[] stepNames, long seed, long attemptSeed, int attempts, WorkState state,
            long[] stepNanos) {
        this.generator = generator;
        this.sourceId = sourceId;
        this.width = width;
        this.height = height;
        this.tileSize = tileSize;
        this.tiles = tiles;
        this.kinds = kinds;
        this.stepNames = stepNames;
        this.seed = seed;
        this.attemptSeed = attemptSeed;
        this.attempts = attempts;
        grid = new IntGrid(width, height);
        grid.copyFrom(state.grid);
        layers = new TileLayers(width, height);
        layers.copyFrom(state.layers);
        objects = new PlacedObjects();
        objects.copyFrom(state.objects);
        shared = new com.badlogic.gdx.utils.ObjectMap<>(state.shared);
        this.stepNanos = stepNanos;
    }

    /** The same level data under another seed and attempt count (a restore ran the attempt seed as attempt 0). */
    GeneratedLevel(GeneratedLevel other, long seed, long attemptSeed, int attempts) {
        this.generator = other.generator;
        this.sourceId = other.sourceId;
        this.width = other.width;
        this.height = other.height;
        this.tileSize = other.tileSize;
        this.tiles = other.tiles;
        this.kinds = other.kinds;
        this.stepNames = other.stepNames;
        this.seed = seed;
        this.attemptSeed = attemptSeed;
        this.attempts = attempts;
        this.grid = other.grid;
        this.layers = other.layers;
        this.objects = other.objects;
        this.shared = other.shared;
        this.stepNanos = other.stepNanos;
    }

    /**
     * Builds the map (on the render thread: it uses the loaded tile source map's tilesets). Returns this.
     *
     * @param pixelsPerUnit the renderer's pixels per world unit
     */
    public GeneratedLevel finish(float pixelsPerUnit) {
        if (map == null) {
            TiledMap source = tiles == null ? null : generator.assets().get(tiles, TiledMap.class);
            tiled = MapBuilder.build(width, height, tileSize, layers, objects, source);
            map = TileMap.of(tiled, sourceId + " (seed " + seed + ")", pixelsPerUnit);
            tileUnits = tileSize / pixelsPerUnit;
        }
        return this;
    }

    /**
     * The map.
     *
     * @throws IllegalStateException before {@link #finish}
     */
    public TileMap map() {
        if (map == null) {
            throw new IllegalStateException("call finish(pixelsPerUnit) first (on the render thread)");
        }
        return map;
    }

    public long seed() {
        return seed;
    }

    /** The seed of the attempt that succeeded (the seed itself when the first did). */
    public long attemptSeed() {
        return attemptSeed;
    }

    public int attempts() {
        return attempts;
    }

    /** The pipeline's or level graph's asset ID. */
    public String pipeline() {
        return sourceId;
    }

    /** The pipeline's or level graph's asset ID (the same as {@link #pipeline()}; F-073). */
    public String sourceId() {
        return sourceId;
    }

    /** The asset ID of the tile source map the layers' tile IDs refer to, or null. */
    public String tilesId() {
        return tiles;
    }

    /** Tile size in pixels. */
    public int tileSize() {
        return tileSize;
    }

    public IntGrid grid() {
        return grid;
    }

    public CellKinds kinds() {
        return kinds;
    }

    public TileLayers layers() {
        return layers;
    }

    public PlacedObjects objects() {
        return objects;
    }

    /**
     * The objects on the {@code markers} layer (F-077): markers copied from rooms (each with the property {@code room},
     * the room's map ID), and places and cover points. They are not spawned; read them for camera points, spawn spots
     * and points of interest.
     */
    public java.util.List<PlacedObjects.PlacedObject> markers() {
        java.util.List<PlacedObjects.PlacedObject> out = new java.util.ArrayList<>();
        for (PlacedObjects.PlacedObject o : objects.all()) {
            if (dev.ember2d.kit.procgen.build.MapBuilder.MARKERS.equals(o.layer)) {
                out.add(o);
            }
        }
        return out;
    }

    /** A value a step shared (for example the room graph, {@code "rooms"}), or null. */
    @SuppressWarnings("unchecked")
    public <T> T shared(String key) {
        return (T) shared.get(key);
    }

    /** Nanoseconds each step (a graph's nodes in run order) took in the successful attempt. */
    public long stepNanos(int i) {
        return stepNanos[i];
    }

    public int stepCount() {
        return stepNanos.length;
    }

    /** A pipeline step's name, or a graph node's ID (run order). */
    public String stepName(int i) {
        return stepNames[i];
    }

    /** The start mark's cell middle in world units (after {@link #finish}; cells before), or null without one. */
    public Vector2 start(Vector2 out) {
        return markPoint("start", out);
    }

    public Vector2 exit(Vector2 out) {
        return markPoint("exit", out);
    }

    private Vector2 markPoint(String name, Vector2 out) {
        GridPoint2 p = grid.mark(name);
        return p == null ? null : out.set((p.x + 0.5f) * tileUnits, (p.y + 0.5f) * tileUnits);
    }

    /** A checksum of the cells, marks, painted tiles and objects: equal levels give equal checksums everywhere. */
    public long checksum() {
        return checksum(grid, layers, objects);
    }

    /** The level checksum of a grid, layers and objects (also a graph node's, F-072). */
    static long checksum(IntGrid grid, TileLayers layers, PlacedObjects objects) {
        long h = Checksum.START;
        for (int c : grid.cells()) {
            h = Checksum.add(h, c);
        }
        java.util.List<String> marks = new java.util.ArrayList<>();
        for (String m : grid.markNames()) {
            marks.add(m);
        }
        for (String m : new java.util.TreeSet<>(marks)) {
            GridPoint2 p = grid.mark(m);
            h = Checksum.add(Checksum.add(Checksum.add(h, m), p.x), p.y);
        }
        h = layers.checksum(h);
        return objects.checksum(h);
    }

    /**
     * The built map as a Tiled {@code .tmx} (after {@link #finish}); the dev tools write it to a file (file types stay
     * out of the kits' public API, rule 11).
     */
    public String toTmx() {
        return TmxWriter.write(map().tiled());
    }

    /** The map structure (the shared tilesets stay with the asset manager). */
    @Override
    public void dispose() {
        if (tiled != null) {
            tiled.dispose();
        }
    }
}
