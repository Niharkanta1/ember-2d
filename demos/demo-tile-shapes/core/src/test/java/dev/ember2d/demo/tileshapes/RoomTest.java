package dev.ember2d.demo.tileshapes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.light.OccluderIndex;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The room's per-tile shapes (F-067), headless: the real map and tileset load with stand-in graphics, Box2D steps
 * crates down the slopes and onto the plank, and the lamp can fly between all its waypoints on the nav grid.
 */
class RoomTest {

    static final float DT = 1f / 60f;
    static TiledMap tiled;
    static Room room;

    @BeforeAll
    static void load() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        GL20 gl = stub(GL20.class);
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.app = stub(Application.class);
        tiled = new TmxMapLoader().load("assets/maps/room.tmx");
        room = new Room(TileMap.of(tiled, "room.tmx", 16f));
    }

    @AfterAll
    static void unload() {
        tiled.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    @SuppressWarnings("unchecked")
    static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (r == boolean.class) {
                return false;
            } else if (r == int.class) {
                return 0;
            } else if (r == long.class) {
                return 0L;
            } else if (r == float.class) {
                return 0f;
            } else if (r == String.class) {
                return "";
            } else if (r == Application.ApplicationType.class) {
                return Application.ApplicationType.HeadlessDesktop;
            }
            return null;
        });
    }

    @Test
    void everyShapedTileIsPlaced() {
        TileShapes shapes = room.map.shapes();

        // 4 slopes, 2 half blocks, 1 rock, 4 planks, 12 pillar cells
        assertThat(shapes.size()).isEqualTo(23);
        assertThat(shapes.count(TileShapeUse.COLLISION)).isEqualTo(11);
        assertThat(shapes.count(TileShapeUse.OCCLUDER)).isEqualTo(19);
        assertThat(shapes.count(TileShapeUse.NAV)).isEqualTo(19);
    }

    @Test
    void theFlippedSlopeFallsToTheRight() {
        TileShapes shapes = room.map.shapes();

        assertThat(shapes.contains(5.2f, 1.5f, TileShapeUse.COLLISION)).isTrue();    // high on its left
        assertThat(shapes.contains(5.8f, 1.5f, TileShapeUse.COLLISION)).isFalse();   // open on its right
        assertThat(shapes.contains(3.8f, 1.5f, TileShapeUse.COLLISION)).isTrue();    // the unflipped one rises right
    }

    @Test
    void pillarsBlockTheNavGridButNotTheTiles() {
        int s = Room.NAV_SUBDIVISIONS;

        assertThat(room.map.collision().solid(13, 3)).isFalse();
        assertThat(room.nav.solid(13 * s + 1, 3 * s + 1)).isTrue();
        assertThat(room.nav.solid(13 * s + 2, 3 * s + 1)).isTrue();
        assertThat(room.nav.solid(13 * s, 3 * s + 1)).as("beside the pillar").isFalse();
        assertThat(room.shapeBlocked(13 * s + 1, 3 * s + 1)).isTrue();
        assertThat(room.shapeBlocked(0, 0)).as("a stone cell").isFalse();
    }

    @Test
    void theLampCanFlyBetweenAllWaypoints() {
        float[] w = Room.WAYPOINTS;
        int n = w.length / 2;
        FloatArray path = new FloatArray();
        for (int i = 0; i < n; i++) {
            assertThat(room.planner.walkable(w[i * 2], w[i * 2 + 1])).as("waypoint " + i).isTrue();
            int j = (i + 1) % n;
            assertThat(room.planner.find(w[i * 2], w[i * 2 + 1], w[j * 2], w[j * 2 + 1], path))
                    .as("waypoint " + i + " to " + j).isTrue();
        }
    }

    @Test
    void theSeekerFollowsAPlannedPath() {
        FloatArray path = new FloatArray();
        assertThat(room.planner.find(2.5f, 7.5f, 16.5f, 8.5f, path)).isTrue();
        Seeker seeker = new Seeker(4f);
        seeker.position.set(2.5f, 7.5f);
        seeker.follow(path);

        int frames = 0;
        while (!seeker.update(DT) && frames < 600) {
            frames++;
        }

        assertThat(seeker.arrived()).isTrue();
        assertThat(seeker.position.dst(path.get(path.size - 2), path.get(path.size - 1))).isLessThan(1e-4f);
    }

    @Test
    void occludersComeFromSolidCellsAndShapes() {
        int outlines = room.occluders(new OccluderIndex(4f));

        assertThat(outlines).isGreaterThan(19);
    }

    @Test
    void cratesSlideDownTheSlopeAndRestOnThePlank() {
        World world = new World(false);
        DefaultEventBus events = new DefaultEventBus(false);
        TimeState time = new TimeState(DT);
        Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -20f);
        try {
            assertThat(room.physics(physics)).isEqualTo(11);
            world.addSystem(physics);
            int onSlope = crate(world, 3.75f, 3f);
            int onPlank = crate(world, 7.5f, 7f);

            for (int i = 0; i < 240; i++) {
                world.runPhase(Phase.FIXED, time);
                events.flush();
            }

            Vector2 a = world.get(onSlope, Transform.class).position;
            assertThat(a.x).as("slid down to the left").isLessThan(3.2f);
            assertThat(a.y).as("resting on the floor").isCloseTo(1f + 0.3125f, within(0.05f));
            Vector2 b = world.get(onPlank, Transform.class).position;
            assertThat(b.y).as("held by the one-way plank").isCloseTo(5f + 0.3125f, within(0.05f));
        } finally {
            physics.dispose();
        }
    }

    private static int crate(World world, float x, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        RigidBody body = world.add(e, new RigidBody());
        body.width = 10f / 16f;
        body.height = 10f / 16f;
        body.friction = 0.5f;
        return e;
    }
}
