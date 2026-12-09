package dev.ember2d.kit.common.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collider;
import dev.ember2d.collision.Collision;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapException;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Map worlds at run time (F-079): room changes, transitions, entities, collision and asset groups. */
class RoomRunnerTest {

    static final float PPU = 16f;
    static final float DT = 1f / 60f;

    /**
     * hall (10 x 10) beside the lower half of the tower (10 x 20), bottoms level; attic above the tower (two steps
     * from the hall); vault far away, reached by the hall's door.
     */
    final MapWorld castle = MapWorld.builder(PPU)
            .room("hall", "room.hall", 0, 160, 160, 160)
            .room("tower", "room.tower", 160, 0, 160, 320)
            .room("vault", "room.vault", 800, 0, 160, 160)
            .room("attic", "room.attic", 160, -160, 160, 160)
            .build();

    final World world = new World(false);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final Collision collision = new Collision(world, bus);
    final TimeState time = new TimeState(DT);
    final FakeAssets assets = new FakeAssets();
    final List<String> log = new ArrayList<>();
    final Map<String, String> doorTo = new HashMap<>();
    final int player = world.create();
    final CameraRig rig = new CameraRig();
    final CameraFollow follow = new CameraFollow();
    RoomRunner runner;

    RoomRunnerTest() {
        world.add(player, Transform.class);
        doorTo.put("hall", "vault");
        rig.viewSize.set(8f, 6f);
        follow.target = world.ref(player);
        runner = new RoomRunner(assets, time, world, collision, castle, player, new RoomListener() {
            @Override
            public void roomEntered(WorldRoom room, TileMap map) {
                log.add("enter " + room.name());
            }

            @Override
            public void roomLeft(WorldRoom room, TileMap map) {
                log.add("leave " + room.name());
            }
        }).maps(this::roomMap).spawner(this::spawn).camera(rig, follow);
    }

    /** A room map: a solid floor row, a door object in the hall, an "arrive" object in the vault. */
    TileMap roomMap(WorldRoom room) {
        int w = room.pixelWidth() / 16;
        int h = room.pixelHeight() / 16;
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("width", w);
        tiled.getProperties().put("height", h);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        tiled.getProperties().put("orientation", "orthogonal");
        TiledMapTileLayer solid = new TiledMapTileLayer(w, h, 16, 16);
        solid.setName(TileMap.COLLISION_LAYER);
        StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
        tile.setId(1);
        for (int x = 0; x < w; x++) {
            TiledMapTileLayer.Cell c = new TiledMapTileLayer.Cell();
            c.setTile(tile);
            solid.setCell(x, 0, c);
        }
        tiled.getLayers().add(solid);
        MapLayer markers = new MapLayer();
        markers.setName("markers");
        if (doorTo.containsKey(room.name())) {
            RectangleMapObject door = new RectangleMapObject(16f, 16f, 32f, 32f);   // tiles 1..3, 1..3
            door.setName("door");
            door.getProperties().put("exit", doorTo.get(room.name()));
            if (room.name().equals("hall")) {
                door.getProperties().put("to", "arrive");
            }
            markers.getObjects().add(door);
        }
        if (room.name().equals("vault")) {
            RectangleMapObject arrive = new RectangleMapObject(64f, 16f, 32f, 32f);
            arrive.setName("arrive");
            markers.getObjects().add(arrive);
        }
        tiled.getLayers().add(markers);
        log.add("map " + room.name());
        return TileMap.of(tiled, "maps/" + room.name() + ".tmx", PPU);
    }

    /** Each room spawns one coin and one persistent key. */
    IntArray spawn(World w, TileMap map) {
        IntArray out = new IntArray();
        int coin = w.create();
        w.setName(coin, "coin@" + map.source());
        out.add(coin);
        int key = w.create();
        w.tag(key, RoomRunner.PERSISTENT);
        out.add(key);
        return out;
    }

    /** Whether a probe just above the floor row is stopped by it. */
    boolean floorBlocks() {
        return solidAt(5f, 1.2f);
    }

    /** Whether a small probe at (x, y) moving down by 0.5 hits something. */
    boolean solidAt(float x, float y) {
        int probe = world.create();
        world.add(probe, Transform.class).teleport(x, y);
        world.add(probe, new Collider()).box.set(0f, 0f, 0.5f, 0.5f);
        world.add(probe, new Actor());
        boolean hit = collision.moveAndSlide(probe, 0f, -0.5f).hitY;
        world.destroy(probe);
        return hit;
    }

    Transform hero() {
        return world.get(player, Transform.class);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            runner.update(DT);
        }
    }

    @Test
    void enteringARoomBuildsItsMapCollisionAndEntities() {
        runner.enter("hall", 3f, 2f);
        assertThat(runner.busy()).isFalse();
        assertThat(runner.room().name()).isEqualTo("hall");
        assertThat(log).containsExactly("map hall", "enter hall");
        assertThat(hero().position).isEqualTo(new com.badlogic.gdx.math.Vector2(3f, 2f));
        assertThat(floorBlocks()).as("the hall's floor is solid").isTrue();
        assertThat(runner.spawned().size).isEqualTo(2);
        assertThat(follow.bounds).isEqualTo(new com.badlogic.gdx.math.Rectangle(0f, 0f, 10f, 10f));
        assertThat(runner.progress().visited()).containsExactly("hall");
        assertThat(time.paused()).isFalse();
        assertThatThrownBy(() -> runner.enter("cellar", 0f, 0f)).isInstanceOf(TileMapException.class)
                .hasMessageContaining("cellar");
    }

    @Test
    void walkingOffAnOpenEdgeScrollsIntoTheNeighbourAtTheSameWorldPosition() {
        runner.enter("hall", 9f, 2f);
        int coin = runner.spawned().get(0);
        int key = runner.spawned().get(1);
        rig.position.set(6f, 5f);
        hero().position.set(10.2f, 2f);
        runner.update(DT);

        assertThat(runner.busy()).isTrue();
        assertThat(time.paused()).as("game time paused while scrolling").isTrue();
        assertThat(runner.room().name()).isEqualTo("tower");
        // the hall and the tower share their bottom edge
        assertThat(hero().position.x).isCloseTo(0.2f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(hero().position.y).isCloseTo(2f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(world.isAlive(coin)).as("the hall's entities are gone").isFalse();
        assertThat(world.isAlive(key)).as("persistent entities stay").isTrue();
        assertThat(floorBlocks()).as("the tower's floor").isTrue();
        assertThat(solidAt(5f, 10.5f)).as("the hall's floor row is gone").isFalse();
        assertThat(log).containsExactly("map hall", "enter hall", "map tower", "enter tower");
        assertThat(follow.target).as("the camera slides on its own").isNull();
        assertThat(rig.position.x).as("the camera starts where it was, in tower coordinates").isEqualTo(-4f);
        assertThat(rig.position.y).isEqualTo(5f);

        frames(30);   // 0.4 s at 60 fps is 24 frames
        assertThat(runner.busy()).isFalse();
        assertThat(time.paused()).isFalse();
        assertThat(log).endsWith("leave hall");
        assertThat(follow.target).isNotNull();
        assertThat(rig.position.x).as("clamped into the tower").isEqualTo(4f);
        assertThat(rig.position.y).as("half the view above the floor").isEqualTo(3f);
        assertThat(runner.progress().visited()).containsExactly("hall", "tower");
    }

    @Test
    void theOldMapIsShiftedBesideTheNewRoomWhileScrollingAndRestoredAfter() {
        runner.enter("hall", 9f, 2f);
        TileMap hall = runner.map();
        hero().position.set(10.5f, 2f);
        runner.update(DT);
        MapLayer layer = hall.tiled().getLayers().get(0);
        assertThat(layer.getOffsetX()).as("the hall is 10 units (160 px) left of the tower").isEqualTo(-160f);
        assertThat(layer.getOffsetY()).as("same bottom edge").isZero();
        frames(30);
        assertThat(layer.getOffsetX()).isZero();
        assertThat(layer.getOffsetY()).isZero();
    }

    @Test
    void scrollingUpShiftsTheOldRoomDown() {
        doorTo.clear();
        runner.enter("tower", 3f, 19f);
        TileMap tower = runner.map();
        hero().position.set(3f, 20.3f);
        runner.update(DT);
        assertThat(runner.room().name()).isEqualTo("attic");
        assertThat(hero().position.y).isCloseTo(0.3f, org.assertj.core.data.Offset.offset(1e-4f));
        assertThat(tower.tiled().getLayers().get(0).getOffsetY()).as("20 units below: +320 px in Tiled's y-down")
                .isEqualTo(320f);
    }

    @Test
    void aClosedEdgeIsAWall() {
        runner.enter("hall", 1f, 2f);
        hero().position.set(-0.5f, 2f);
        runner.update(DT);
        assertThat(runner.busy()).isFalse();
        assertThat(runner.room().name()).isEqualTo("hall");
        hero().position.set(3f, 10.5f);
        runner.update(DT);
        assertThat(runner.room().name()).as("nothing above the hall").isEqualTo("hall");
    }

    @Test
    void doorsFadeToTheirArrivalObject() {
        runner.enter("hall", 2f, 2f);
        assertThat(runner.doorAtPlayer()).isNotNull();
        assertThat(runner.useDoor()).isTrue();
        assertThat(runner.useDoor()).as("busy").isFalse();
        frames(9);
        assertThat(runner.cover()).isBetween(0.4f, 0.6f);
        assertThat(runner.room().name()).as("the room changes under full cover").isEqualTo("hall");
        frames(10);
        assertThat(runner.room().name()).isEqualTo("vault");
        assertThat(hero().position).as("bottom centre of the arrive object")
                .isEqualTo(new com.badlogic.gdx.math.Vector2(5f, 1f));
        frames(20);
        assertThat(runner.busy()).isFalse();
        assertThat(runner.cover()).isZero();
        assertThat(time.paused()).isFalse();
        assertThat(log).containsExactly("map hall", "enter hall", "leave hall", "map vault", "enter vault");

        hero().position.set(9f, 9f);
        assertThat(runner.useDoor()).as("not in a door").isFalse();
    }

    @Test
    void doorsToUnknownRoomsFailWhenTheRoomIsEntered() {
        doorTo.put("tower", "nowhere");
        assertThatThrownBy(() -> runner.enter("tower", 1f, 2f)).isInstanceOf(TileMapException.class)
                .hasMessageContaining("maps/tower.tmx").hasMessageContaining("door \"door\"")
                .hasMessageContaining("nowhere");
    }

    @Test
    void neighboursAndDoorTargetsLoadAndFartherRoomsUnload() {
        runner.manageGroups(true);
        runner.enter("hall", 3f, 2f);
        assertThat(assets.loaded).containsExactlyInAnyOrder("room.hall", "room.tower", "room.vault");
        hero().position.set(10.5f, 2f);
        runner.update(DT);
        frames(30);
        // the tower's neighbours: hall and attic; the vault is two steps away now
        assertThat(runner.loadedGroups()).containsExactlyInAnyOrder("room.hall", "room.tower", "room.attic");
        assertThat(assets.unloaded).containsExactly("room.vault");
        runner.dispose();
        assertThat(assets.loaded).isEmpty();
        assertThat(floorBlocks()).as("no grid left").isFalse();
        assertThat(log).endsWith("leave tower");
    }

    @Test
    void aRoomWhoseGroupIsStillLoadingIsEnteredWhenItIsDone() {
        assets.instant = false;
        runner.enter("hall", 3f, 2f);
        assertThat(runner.busy()).isTrue();
        assertThat(runner.room()).isNull();
        runner.update(DT);
        assertThat(runner.room()).isNull();
        assets.done.add("room.hall");
        runner.update(DT);
        assertThat(runner.room().name()).isEqualTo("hall");
        assertThat(runner.busy()).isFalse();
    }

    @Test
    void progressFollowsThePlayerAndRestores() {
        runner.enter("hall", 3f, 2f);
        hero().position.set(4f, 1f);
        WorldProgress p = runner.progress();
        assertThat(p.room()).isEqualTo("hall");
        assertThat(p.x()).isEqualTo(4f);
        RoomRunner other = new RoomRunner(assets, time, world, collision, castle, player, (r, m) -> { })
                .maps(this::roomMap);
        WorldProgress saved = new WorldProgress();
        saved.visit("tower");
        saved.visit("attic");
        other.restore(saved);
        other.enter("hall", 1f, 1f);
        assertThat(other.progress().visited()).containsExactly("tower", "attic", "hall");
    }

    @Test
    void clampViewKeepsTheViewInsideTheRoom() {
        assertThat(RoomRunner.clampView(1f, 8f, 20f)).isEqualTo(4f);
        assertThat(RoomRunner.clampView(19f, 8f, 20f)).isEqualTo(16f);
        assertThat(RoomRunner.clampView(10f, 8f, 20f)).isEqualTo(10f);
        assertThat(RoomRunner.clampView(1f, 30f, 20f)).as("a view wider than the room centres it").isEqualTo(10f);
    }

    /** Groups load at once unless {@link #instant} is false; then only those in {@link #done}. */
    static final class FakeAssets implements Assets {
        final Set<String> loaded = new HashSet<>();
        final List<String> unloaded = new ArrayList<>();
        final Set<String> done = new HashSet<>();
        boolean instant = true;

        @Override
        public <T> T get(String id, Class<T> type) {
            return null;
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            loaded.add(group);
            return new AsyncLoad() {
                @Override
                public String group() {
                    return group;
                }

                @Override
                public void finish() {
                    done.add(group);
                }

                @Override
                public float progress() {
                    return isDone() ? 1f : 0f;
                }

                @Override
                public boolean isDone() {
                    return instant || done.contains(group);
                }
            };
        }

        @Override
        public void unloadGroup(String group) {
            loaded.remove(group);
            unloaded.add(group);
        }

        @Override
        public boolean isLoaded(String id) {
            return true;
        }

        @Override
        public boolean contains(String id) {
            return true;
        }
    }
}
