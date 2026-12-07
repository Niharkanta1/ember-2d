package dev.ember2d.box2d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.EllipseMapObject;
import com.badlogic.gdx.maps.objects.PolygonMapObject;
import com.badlogic.gdx.maps.objects.PolylineMapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.ChainShape;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import dev.ember2d.core.LogConfig;
import dev.ember2d.core.LogLevel;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileShape;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Per-tile collision shapes as Box2D fixtures (F-067, I-1356), stepped headless. */
class Box2dTileShapesTest {

    static final float DT = 1f / 60f;

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -10f);
    final List<String> warnings = new ArrayList<>();

    Box2dTileShapesTest() {
        world.addSystem(physics);
    }

    @BeforeEach
    void logs() {
        LogConfig.resetToDefaults();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> {
            if (level == LogLevel.WARN) {
                warnings.add(message);
            }
        });
    }

    @AfterEach
    void tearDown() {
        physics.dispose();
        LogConfig.resetToDefaults();
    }

    /**
     * 8 x 4 tiles of 16 px (1 unit): a solid floor on row 0; a slope rising to the right at (2,1) against a solid
     * block at (3,1); a one-way line across the middle of (6,1); on row 3 a circle, a concave L and a tiny rectangle.
     */
    static TileMap map() {
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("orientation", "orthogonal");
        tiled.getProperties().put("width", 8);
        tiled.getProperties().put("height", 4);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        TiledMapTileSet set = new TiledMapTileSet();
        TiledMapTile solid = tile(set, 1);
        solid.getProperties().put("solid", true);
        tile(set, 2, new PolygonMapObject(new float[] {0, 0, 16, 16, 16, 0}));
        tile(set, 3, new EllipseMapObject(4, 4, 8, 8));
        tile(set, 4, new PolygonMapObject(new float[] {0, 0, 16, 0, 16, 4, 4, 4, 4, 16, 0, 16}));
        PolylineMapObject line = new PolylineMapObject(new float[] {0, 8, 16, 8});
        line.getProperties().put("oneWay", true);
        tile(set, 5, line);
        tile(set, 6, new RectangleMapObject(2, 2, 0.01f, 0.01f));
        tiled.getTileSets().addTileSet(set);
        TiledMapTileLayer layer = new TiledMapTileLayer(8, 4, 16, 16);
        layer.setName("ground");
        for (int x = 0; x < 8; x++) {
            put(layer, set, x, 0, 1);
        }
        put(layer, set, 2, 1, 2);
        put(layer, set, 3, 1, 1);
        put(layer, set, 6, 1, 5);
        put(layer, set, 0, 3, 3);
        put(layer, set, 1, 3, 4);
        put(layer, set, 7, 3, 6);
        tiled.getLayers().add(layer);
        return TileMap.of(tiled, "code-map", 16f);
    }

    private static TiledMapTile tile(TiledMapTileSet set, int id, MapObject... objects) {
        StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
        tile.setId(id);
        for (MapObject o : objects) {
            tile.getObjects().add(o);
        }
        set.putTile(id, tile);
        return tile;
    }

    private static void put(TiledMapTileLayer layer, TiledMapTileSet set, int x, int y, int id) {
        TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
        cell.setTile(set.getTile(id));
        layer.setCell(x, y, cell);
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    int box(float x, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        RigidBody rb = world.add(e, new RigidBody());
        rb.width = 0.5f;
        rb.height = 0.5f;
        return e;
    }

    Vector2 pos(int e) {
        return world.get(e, Transform.class).position;
    }

    private static TileShape at(TileShapes shapes, int x, int y) {
        com.badlogic.gdx.utils.Array<TileShape> out = new com.badlogic.gdx.utils.Array<>();
        shapes.inCell(x, y, TileShapeUse.COLLISION, out);
        return out.first();
    }

    @Test
    void shapesBecomeTheRightBox2dShapes() {
        TileShapes shapes = map().shapes();

        assertThat(kind(at(shapes, 2, 1))).isEqualTo(PolygonShape.class);   // convex triangle
        assertThat(kind(at(shapes, 0, 3))).isEqualTo(CircleShape.class);
        assertThat(kind(at(shapes, 1, 3))).isEqualTo(ChainShape.class);     // concave L
        assertThat(kind(at(shapes, 6, 1))).isEqualTo(ChainShape.class);     // polyline
        assertThat(TileShapeFixtures.shape(at(shapes, 7, 3))).as("too small").isNull();
    }

    private static Class<?> kind(TileShape s) {
        Shape shape = TileShapeFixtures.shape(s);
        try {
            return shape.getClass();
        } finally {
            shape.dispose();
        }
    }

    @Test
    void addTileShapesCountsFixturesAndSkipsDegenerateShapes() {
        assertThat(physics.addTileShapes(map().shapes())).isEqualTo(4);
        assertThat(warnings).anyMatch(w -> w.contains("1 collision shape(s) too small"));
    }

    @Test
    void aBoxSlidesDownTheSlope() {
        TileMap map = map();
        physics.addTileGrid(map.collision());
        physics.addTileShapes(map.shapes());
        int crate = box(2.7f, 2.6f);   // above the slope's upper half

        steps(180);

        assertThat(pos(crate).x).as("slid left, down the slope").isLessThan(2.2f);
        assertThat(pos(crate).y).as("came to rest on the floor").isCloseTo(1.25f, within(0.1f));
    }

    @Test
    void oneWayLinesHoldFromAboveAndLetBodiesUpFromBelow() {
        TileMap map = map();
        physics.addTileGrid(map.collision());
        physics.addTileShapes(map.shapes());
        int riser = box(6.5f, 1.25f);   // between the floor (top 1) and the line (1.5)
        steps(1);
        world.get(riser, RigidBody.class).setVelocity(0f, 6f);

        steps(240);

        assertThat(pos(riser).y).isCloseTo(1.75f, within(0.03f));
    }

    @Test
    void everyTaggedOrUntaggedShapeCountsAsCollision() {
        TileShapes shapes = map().shapes();
        int collision = shapes.count(TileShapeUse.COLLISION);

        assertThat(collision).isEqualTo(5);
    }
}
