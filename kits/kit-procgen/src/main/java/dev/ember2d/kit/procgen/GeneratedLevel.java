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
    private final Pipeline pipeline;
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
        this.generator = generator;
        this.pipeline = pipeline;
        this.seed = seed;
        this.attemptSeed = attemptSeed;
        this.attempts = attempts;
        grid = new IntGrid(pipeline.width, pipeline.height);
        grid.copyFrom(c.grid);
        layers = new TileLayers(pipeline.width, pipeline.height);
        layers.copyFrom(c.layers);
        objects = new PlacedObjects();
        objects.copyFrom(c.objects);
        shared = new com.badlogic.gdx.utils.ObjectMap<>(c.shared);
        this.stepNanos = stepNanos;
    }

    /**
     * Builds the map (on the render thread: it uses the loaded tile source map's tilesets). Returns this.
     *
     * @param pixelsPerUnit the renderer's pixels per world unit
     */
    public GeneratedLevel finish(float pixelsPerUnit) {
        if (map == null) {
            TiledMap source = pipeline.tiles == null ? null : generator.assets().get(pipeline.tiles, TiledMap.class);
            tiled = MapBuilder.build(pipeline.width, pipeline.height, pipeline.tileSize, layers, objects, source);
            map = TileMap.of(tiled, pipeline.id + " (seed " + seed + ")", pixelsPerUnit);
            tileUnits = pipeline.tileSize / pixelsPerUnit;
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

    public String pipeline() {
        return pipeline.id;
    }

    public IntGrid grid() {
        return grid;
    }

    public CellKinds kinds() {
        return pipeline.kinds;
    }

    public TileLayers layers() {
        return layers;
    }

    public PlacedObjects objects() {
        return objects;
    }

    /** A value a step shared (for example the room graph, {@code "rooms"}), or null. */
    @SuppressWarnings("unchecked")
    public <T> T shared(String key) {
        return (T) shared.get(key);
    }

    /** Nanoseconds each step took in the successful attempt. */
    public long stepNanos(int i) {
        return stepNanos[i];
    }

    public int stepCount() {
        return stepNanos.length;
    }

    public String stepName(int i) {
        return pipeline.stepNames[i];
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
        long h = Checksum.START;
        for (int c : grid.cells()) {
            h = Checksum.add(h, c);
        }
        for (String m : new java.util.TreeSet<>(markNames())) {
            GridPoint2 p = grid.mark(m);
            h = Checksum.add(Checksum.add(Checksum.add(h, m), p.x), p.y);
        }
        h = layers.checksum(h);
        return objects.checksum(h);
    }

    private java.util.List<String> markNames() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String m : grid.markNames()) {
            out.add(m);
        }
        return out;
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
